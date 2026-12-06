package Micro.Actions.Combat.Decisioning.Combat.Dress
import Micro.Actions.Combat.Decisioning.Combat.Combat

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineBack
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineForward
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineVerdict
import Micro.Actions.Combat.Decisioning.Formation.CrescentLine
import Micro.Actions.Combat.Decisioning.Formation.OverwhelminglyStronger
import Micro.Actions.Combat.Decisioning.Formation.VanguardSnapshot
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import Micro.Agency.Commander
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.SquadState
import Utilities.Latch

/**
 * Formation approach (owner order: fight positions, never charges):
 * a warrior the duel sends to fight with nothing hittable and no
 * contact dresses the line instead of attack-moving - slots when
 * scattered, hold when slotted, creep when dressed with a target past
 * the gun. Melee closes anyway, retreats march home, active chases
 * stay with the duel, overwhelming lines charge as today. Returns true
 * when it moved or held the unit.
 */
object ApproachEnemyFormation extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && unit.canMove
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Formation distance, in tiles (owner order): dress the line once a
   * seen enemy stands inside it - fifteen against Terran siege tanks
   * (their shells outrange the line), twelve against everyone else.
   * Farther out the march owns the walk.
   */
  def formationRangeTiles(terranSieged: Boolean): Double =
    if (terranSieged) 15.0 else 12.0

  /**
   * Nearest tracked enemy warrior (game seam for the steps below): a tracked
   * foe is enough - the line aligns the moment the enemy is tracked, never
   * only once it walks into sight. Sight-gated readers keep their own
   * visible-only seam below - dressing forward stays a sighted act,
   * falling back to the pack never was one.
   */
  private def nearestDetectedFoe(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_))
  }

  /**
   * Foe centroid (thin game seam over one unit): the middle of every
   * tracked enemy warrior inside the anchor band - the line dresses a
   * crescent around the pack, never a blob around the nearest foe.
   * Empty past the anchor: the march owns those frames, never a walk
   * at ghosts.
   */
  private def foeCentroid(unit: FriendlyUnitInfo): Option[Pixel] = {
    val foes = unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.unitClass.isWarrior &&
      unit.pixelDistanceEdge(t) <= AdjustLineVerdict.anchorTiles * 32.0).map(_.pixel).toSeq
    if (foes.isEmpty) None else Some(Maff.centroid(foes))
  }

  /**
   * Line snapshot (one shared read for both dress legs and the
   * attack leash): Pending drill with a quiet pack, a tracked foe
   * inside the twenty-tile anchor, plus this hull's own gap and the
   * pack average the steps below walk to. Positioning never owns a
   * fighting frame (architectural ban): the moment any mate fights,
   * the duel owns every frame and the snapshot stands down, no
   * per-hull exception. Pure read, no verdict - the predicates below
   * own the gaps, so the legs never disagree about the frame.
   */
  private def lineSnapshot(unit: FriendlyUnitInfo): Option[(VanguardSnapshot, Pixel, Double, Double)] = {
    if ( ! unit.unitClass.isWarrior || ! unit.canMove) return None

    val drilling = unit.squad.exists(squad => SquadState.update(squad, With.frame) == SquadState.FormationPending)
    val mates = unit.squad.map(_.units.filter(u => u.alive && u.unitClass.isWarrior)).getOrElse(Seq.empty)
    if (mates.size < 2) return None

    nearestDetectedFoe(unit) match {
      case None => None
      case Some(foe) =>
        // Static push (owner order): inside ten tiles of enemy buildings
        // with local advantage the pack pushes instead of falling back -
        // the fallback would walk the fight away from the wall it came to
        // breach. One decider for every fallback leg (MarchDress), read
        // here so the duel and the march never disagree at the wall.
        // Local window is the push window, never a second vintage.
        // Scan is the shared wallScan: same filters the leg ran inline.
        // Tanks gate the push (owner order): a covered wall waits for the
        // maxed army or an explicit forced fight, never pushes on odds.
        val shellTiles =
          Micro.Actions.Combat.Maneuvering.ArtilleryKeepOff.nearestShellTiles(unit)
        val (breakDragoons, breakTanks) = Tactic.Squads.Decisions.CanBreakThroughTanks.counts()
        val (wallUs, wallFoe) =
          Tactic.Squads.Decisions.MarchDress.localSkim(unit, With.units.ours.view)
        if (Tactic.Squads.Decisions.MarchDress.shouldPushThrough(
          Tactic.Squads.Decisions.MarchDress.nearestEnemyBuildingTiles(unit),
          wallUs, wallFoe) &&
          Tactic.Squads.Decisions.CanBeatTanksDefence.check(
            With.self.supplyUsed200,
            Tactic.Squads.Decisions.CanBeatTanksDefence.forcedToFightUnit(unit),
            shellTiles, breakDragoons, breakTanks)) return None

        // Crescent anchor (owner order, 15Drag_v_16Drag): the line
        // dresses around the centroid of all tracked enemies inside the
        // anchor band, never a blob around the nearest foe - the line
        // converges instead of donating its vanguard.
        val centroid = foeCentroid(unit).getOrElse(return None)
        val own = unit.pixelDistanceCenter(centroid) * Maff.inv32
        val gaps = mates.map(m => m.pixelDistanceCenter(centroid) * Maff.inv32)
        val avg = gaps.sum / gaps.size
        val snap = VanguardSnapshot(
          drilling,
          packFighting(unit),
          wallUs,
          wallFoe,
          unit.totalHealth,
          unit.pixelRangeAgainst(foe),
          foe.pixelRangeAgainst(unit),
          unit.totalHealth,
          foe.totalHealth,
          unit.dpfOnNextHitAgainst(foe),
          foe.dpfOnNextHitAgainst(unit),
          own,
          avg)
        Some((snap, centroid, own, avg))
    }
  }

  /**
   * Vanguard verdict (one filter over the shared snapshot for the
   * fallback leg and the attack leash): this hull ahead of its squad
   * average past the gate - unless the hull outranges its foe and
   * outguns the duel half again (owner order): a won trade plants
   * and shoots, only open duels dress - one predicate so the
   * fallback, the leash and the ledger never disagree about who the
   * vanguard is. Never behind hulls: the advance verdict below owns
   * those frames, never this one.
   */
  private def vanguardVerdict(unit: FriendlyUnitInfo): Option[(Pixel, Double, Double)] =
    lineSnapshot(unit).collect {
      case (snap, centroid, own, avg) if AdjustLineVerdict.appliesYield(snap, AdjustLineBack.vanguardGateTiles) => (centroid, own, avg)
    }

  /**
   * Rear verdict (advance leg only, never the leash): this hull
   * behind its squad average past the same gate - the forward twin
   * of the vanguard above, same snapshot, opposite gap. aheadOfPack
   * never reads it: a lagging hull is no vanguard, and the drill
   * leash must not hold it back.
   */
  private def rearVerdict(unit: FriendlyUnitInfo): Option[(Pixel, Double, Double)] =
    lineSnapshot(unit).collect {
      case (snap, centroid, own, avg) if AdjustLineVerdict.appliesAdvance(snap, AdjustLineBack.vanguardGateTiles) => (centroid, own, avg)
    }

  /** Ahead of the pack (thin read over the verdict above): the attack
    * leash asks this instead of re-deriving the vanguard. */
  def aheadOfPack(unit: FriendlyUnitInfo): Boolean = vanguardVerdict(unit).isDefined

  /** Wins standing (shared read for the plant legs): longer gun billing
    * this foe at three-to-two with no blades on top - a won trade plants
    * and shoots instead of poking; the poke's in-out cadence dithers
    * against fast closers and donates the won trade loading it. Blades
    * on top veto the stand (contact band): a planted hull under blades
    * is carved, so the poke keeps the feet. */
  def winsStanding(unit: FriendlyUnitInfo, foe: UnitInfo): Boolean = {
    if ( ! AdjustLineVerdict.outranges(unit.pixelRangeAgainst(foe), foe.pixelRangeAgainst(unit))) return false

    if ( ! AdjustLineVerdict.standsWinning(unit.totalHealth, foe.totalHealth, unit.dpfOnNextHitAgainst(foe), foe.dpfOnNextHitAgainst(unit))) return false

    val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    nearestMeleeTiles > packContactTiles
  }

  /** Nearest living warrior mate (thin read for the rally below). */
  private def rallyMate(unit: FriendlyUnitInfo): Option[UnitInfo] =
    Maff.minBy(unit.squad.map(_.units.filter(u =>
      u.alive && u.id != unit.id && u.unitClass.isWarrior)).getOrElse(Seq.empty))(
      unit.pixelDistanceCenter(_))

  /** Safe to rally (thin read for the rally below): no tracked foe
    * able to attack inside six tiles past its own range. */
  private def rallySafe(unit: FriendlyUnitInfo): Boolean =
    unit.matchups.threats.view.filter(_.likelyStillThere).forall(t =>
      ! AdjustLineVerdict.threatensWithMargin(unit.pixelDistanceEdge(t) * Maff.inv32, t.pixelRangeAgainst(unit) * Maff.inv32))

  /** Rally-eligible (thin read for the gate below): safe and alone
    * with a latched walk - the march flap parks these hulls standing. */
  private def rallyEligible(unit: FriendlyUnitInfo): Boolean =
    rallyMate(unit).exists(mate =>
      AdjustLineVerdict.rallyLatched(unit.id, rallySafe(unit), unit.pixelDistanceCenter(mate) * Maff.inv32))

  /**
   * Rally the pack (owner order): with no foe able to attack inside
   * six tiles past its own range and no friendly combat unit inside
   * two tiles, dressing the line poses alone for nobody - the hull
   * walks to the nearest mate instead. The verdict latch holds the
   * walk through the band; threat releases it the same frame.
   * Returns true when it moved.
   */
  def rallyPack(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val mate = rallyMate(unit).getOrElse(return false)
    if ( ! AdjustLineVerdict.rallyLatched(unit.id, rallySafe(unit), unit.pixelDistanceCenter(mate) * Maff.inv32)) return false

    unit.agent.decision.set(mate.pixel.walkablePixel)
    combat.maneuvers.move()
    unit.agent.act("RallyPack")

    true
  }

  /**
   * AdjustLine seam (owner order: never pose ahead of the pack): a hull
   * ahead of the average walks straight back to average-minus-tolerance
   * instead of dueling alone. Shared by engage()'s first claim and the
   * Formation behavior so both draw the same line.
   */
  def adjustLine(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    // Rally first (owner order, 4+3Zeal): a hull scattered past half
    // a tile from its nearest mate walks to the pack instead of
    // dressing at the enemy alone - the line advances as one, never
    // piecemeal. Once inside the band the verdict below dresses it.
    rallyMate(unit).filter(mate =>
      AdjustLineVerdict.rejoinsPack(unit.pixelDistanceCenter(mate.pixel) * Maff.inv32)) match {
      case Some(mate) => walkToMate(unit, combat, mate.pixel)
      case None => vanguardVerdict(unit) match {
        case Some((foe, own, avg)) =>
          // Ahead of the pack: yield back toward the line (unchanged).
          walkDressedStep(unit, combat, foe, AdjustLineBack.yieldStep(own, avg))
        case None =>
          // Behind the pack (owner order, Drag_v_HydraUpg): walk up to
          // the line - the forward twin of the yield above, same walk,
          // opposite step. Never the leash: aheadOfPack reads the
          // vanguard verdict only.
          rearVerdict(unit) match {
            case None => false
            case Some((foe, own, avg)) =>
              walkDressedStep(unit, combat, foe, AdjustLineForward.advanceStep(own, avg))
          }
      }
    }
  }

  /**
   * Dressed walk (shared legs for both dress directions): loaded
   * volleys plant first, then the step walks. The direction lives in
   * the pinned step kernels, never here - this only executes.
   */
  private def walkDressedStep(unit: FriendlyUnitInfo, combat: Combat, foe: Pixel, stepTiles: Double): Boolean = {
    if (plantsVolley(unit)) return false

    val stepped = unit.pixel.project(foe, stepTiles * 32.0).walkablePixel
    unit.agent.decision.set(stepped)
    combat.maneuvers.move()
    unit.agent.act("AdjustLine")

    true
  }

  /** Loaded volleys plant first (owner order, ZDLH stand-off):
   * stepping a loaded gun out of its own firing solution donates
   * the volley for footwork. The duel owns the frame instead. One
   * check for every dress leg - the rally below plants like the
   * ladder above. */
  private def plantsVolley(unit: FriendlyUnitInfo): Boolean =
    VolleyHold.shouldVolley(
      retreating = false,
      unit.cooldownLeft,
      unit.matchups.targetsInRange.nonEmpty)

  /** Rally walk (shared legs for the dress approach): a scattered
   * hull walks to its nearest mate - the line advances as one, never
   * piecemeal through the forming gap. Same plant-first rule as the
   * dressed step above, same act on the chain. */
  private def walkToMate(unit: FriendlyUnitInfo, combat: Combat, mate: Pixel): Boolean = {
    if (plantsVolley(unit)) return false

    unit.agent.decision.set(mate.walkablePixel)
    combat.maneuvers.move()
    unit.agent.act("AdjustLine")

    true
  }

  /** Dress release margin, in tiles: the line holds formation past the
   * edge it formed at, instead of flapping on sight flicker. */
  val releaseMarginTiles: Double = 1.5

  /** Screen hold, in tiles: a screened stride stops this past gun range,
   * so guns walk with the line but never enter contact before the blades. */
  val screenHoldTiles: Double = 1.0

  /**
   * Screened stride (pure tiles for the suite): an unscreened stride
   * walks whole; a screened one clamps so the gap stays past gun range
   * plus the hold instead of freezing the hull ten tiles out.
   */
  def screenedStride(screened: Boolean, strideTiles: Double, gapTiles: Double, rangeTiles: Double): Double =
    if ( ! screened) strideTiles
    else math.max(0.0, math.min(strideTiles, gapTiles - rangeTiles - screenHoldTiles))

  /** Pack contact, in tiles: an enemy this close to any blade means the pack brawls. */
  val packContactTiles: Double = 2.0

  /** Pack release, in tiles: the dress resumes only once every blade stands this clear. */
  val packReleaseTiles: Double = 3.5

  /**
   * Pack fight signs (pure booleans for the suite): one fighting mate
   * releases the dress - firing, engaged upon, holding a hittable
   * target, standing inside an enemy gun, or with an enemy inside
   * contact range. The 2.0 edge is the entry; the all-clear below is
   * the release.
   */
  def packMateFights(
    fired: Boolean,
    engagedUpon: Boolean,
    hasHittable: Boolean,
    hasThreatInRange: Boolean,
    nearestFoeTiles: Double): Boolean =
    fired || engagedUpon || hasHittable || hasThreatInRange || nearestFoeTiles <= packContactTiles

  /**
   * Pack all-clear (pure booleans for the suite): the dress resumes
   * only with no fight sign on the mate and every foe past the release
   * band - the 2.0/3.5 hysteresis never flaps the line on the edge.
   */
  def packClear(
    fired: Boolean,
    engagedUpon: Boolean,
    hasHittable: Boolean,
    hasThreatInRange: Boolean,
    nearestFoeTiles: Double): Boolean =
    ! fired && ! engagedUpon && ! hasHittable && ! hasThreatInRange && nearestFoeTiles > packReleaseTiles

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! eligible(unit, combat)) return false

    // Rally the pack (owner order): safe and alone never dresses -
    // no foe in range-plus-six and no mate in two tiles walks to the
    // nearest mate instead of posing the line for nobody.
    if (rallyPack(unit, combat)) return true

    // AdjustLine (owner order: never pose ahead of the pack): while the
    // line is still forming, a hull standing ahead of its squad average
    // walks back to average-minus-tolerance instead of dueling alone -
    // the alternative is exactly the donated vanguard we keep burying.
    if (adjustLine(unit, combat)) return true

    unit.agent.act("Dress")

    // Single-rank crescent (owner order, 15Drag_v_16Drag): one shared
    // anchor - the nearest tracked enemy to the pack centroid - and one
    // arc at twelve and a half tiles. Hulls take slots in tangent
    // order and never cross; arrived hulls hold the rank instead of
    // milling. The metronome, the march slots and the stall nudge each
    // read a different picture of the enemy - the arc replaces all
    // three with one vintage.
    if (crescentStep(unit, combat)) return true

    // Explicit hold, not the stationary skip: a standing hull keeps
    // whatever order it already holds (map attack-moves, stale
    // marches), so the freeze must own the order outright - one
    // hold through the door (MoveHold), never a bypass-then-hold
    // double.
    Commander.hold(unit)

    true
  }

  /**
   * Crescent step (one shared arc for the pack): the slot of this hull
   * on the twelve-and-a-half arc around the nearest tracked enemy to
   * the pack centroid, walked in tangent order. Arrived hulls hold the
   * rank; blind packs hold the line. None means hold above.
   */
  private def crescentStep(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val mates = unit.squad.map(_.units.filter(u => u.alive && u.unitClass.isWarrior)).getOrElse(Seq.empty)
    if (mates.size < 2) return false

    val centroid = Maff.centroid(mates.map(_.pixel))
    val anchor = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.unitClass.isWarrior))(
      t => t.pixelDistanceCenter(centroid)).getOrElse(return false)
    val anchorPx = (anchor.pixel.x.toDouble, anchor.pixel.y.toDouble)
    val facingPx = (centroid.x.toDouble, centroid.y.toDouble)
    // Closing rank (owner order, Zeal_v_Lings): the arc walks down at
    // the enemy while out of contact instead of posing at twelve and
    // a half - slots are a direction, never a destination.
    val gaps = mates.map(m => (m.pixel.x.toDouble, m.pixel.y.toDouble))
    val avg = CrescentLine.packGapToAnchor(gaps, anchorPx)
    // Race split (owner order): the same crescent dresses outside
    // siege shells against sieged tanks, twelve and a half elsewhere.
    val sieged = unit.matchups.threats.exists(t =>
      t.likelyStillThere && Terran.SiegeTankSieged(t))
    val radius = CrescentLine.closingRadius(avg, CrescentLine.rankRadius(sieged))
    val slots = CrescentLine.slots(
      anchor = anchorPx,
      facing = facingPx,
      count = mates.size,
      radiusTiles = radius,
      spacingTiles = CrescentLine.spacingTiles)
    // Tangent order (no crossing): hulls and slots pair along the arc
    // tangent in the same order.
    val tx = -(facingPx._2 - anchorPx._2)
    val ty = facingPx._1 - anchorPx._1
    val order = mates.sortBy(m => m.pixel.x * tx + m.pixel.y * ty)
    val idx = order.indexWhere(_.id == unit.id)
    if (idx < 0) return false

    val slot = slots(idx)
    val slotPx = Pixel(slot._1.toInt, slot._2.toInt).walkablePixel
    if (unit.pixelDistanceCenter(slotPx) <= 16.0) {
      Commander.hold(unit)

      return true
    }

    unit.agent.decision.set(slotPx)
    combat.maneuvers.move()

    true
  }

  /**
   * Seen enemy warrior inside formation range: the line dresses for it
   * (fifteen against Terran siege tanks, twelve against everyone
   * else), never blind and never across the map. Shared with the Close
   * outer gate, so the duel never charges what the line should dress.
   */
  def seenNearFoe(unit: FriendlyUnitInfo): Boolean = {
    val terranSieged = With.enemies.exists(_.isTerran) &&
      With.units.enemy.exists(e => e.alive && e.likelyStillThere && Terran.SiegeTankSieged(e))
    Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.visible && t.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).exists(_ <= formationRangeTiles(terranSieged))
  }
  /**
   * Formation gate (shared with the Hunt stage): the dressed line owns
   * outranged frames, so a ghost hunt never walks it out of formation.
   */
  def eligible(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! unit.unitClass.isWarrior || ! unit.canMove) return false
    if (unit.agent.isScout) return false
    // Hittable frames belong to the duel, contact belongs to the kite.
    if (unit.matchups.targetsInRange.nonEmpty) return false
    if (unit.matchups.threatsInRange.nonEmpty) return false
    // Lone warriors duel, never dress: with no pack there are no slots
    // to hold, and holding hands the chaser a free walk-in to our wall.
    if (isLone(unit)) return false
    // Retreats march home; visible runners stay with the duel, ghosts
    // and approachers dress instead of attack-moving at stale pixels.
    // Let them walk into the dressed line instead of meeting them
    // halfway - only a visibly fleeing target keeps its chase.
    if (combat.shouldRetreat) return false
    if (combat.shouldChase && combat.target.exists(t => t.visible && t.likelyStillThere && t.speedApproaching(unit) < 0)) return false

    // Stragglers rally, they never dress: past the leash the march owns
    // the frame (rally, catch-up), inside it the line owns it. Same six
    // tiles the kite leash reads - one distance for pack cohesion.
    // Squadless hulls march: without a pack there is nothing to dress.
    if (unit.squad.isEmpty) return false
    // Safe-and-alone rally owns the frame before any dress gate:
    // stragglers past the leash mill in the march flap
    // (AdvanceGate vs FormationPending) standing far from any friend
    // instead of regrouping - walking to the nearest mate converges
    // the pack the march never regroups. Retreats and chases above
    // already own their frames; the latch releases on threat.
    if (rallyEligible(unit)) return true
    if (farFromPack(unit)) return false
    // The pack fights together (owner order): NObody dresses while a
    // mate fights - one hull dueling while the rest pose is a donation
    // in detail, ranged arc or not. Entry on any fight sign, release
    // only once every mate stands clear (2.0/3.5 band, no boundary
    // flap). Pre-contact approach keeps its dress: no fight sign, no
    // release.
    if (packFighting(unit)) return false
    // Dress on a seen enemy inside formation range, and hold the dress
    // past its edge: sight flicker at the boundary must not flap the
    // line between dressing and charging every other frame. Farther
    // out the march owns the walk. Overwhelming lines charge as today.
    if ( ! dressLatched(unit)) return false
    if (OverwhelminglyStronger.skipFormation(unit)) return false

    true
  }

  /**
   * Dress latch (sight hysteresis): forms up on a seen enemy inside
   * the formation range and releases past it with margin - or the
   * moment the duel owns the frame. Shared with the Close outer gate,
   * so the duel never charges what the line should dress.
   */
  private val dressLatch = new Latch

  private def dressLatched(unit: FriendlyUnitInfo): Boolean = {
    val terranSieged = With.enemies.exists(_.isTerran) &&
      With.units.enemy.exists(e => e.alive && e.likelyStillThere && Terran.SiegeTankSieged(e))
    val nearestSeenFoeTiles = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.visible && t.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    dressLatch(
      unit.id,
      fires = nearestSeenFoeTiles <= formationRangeTiles(terranSieged),
      releases = nearestSeenFoeTiles > formationRangeTiles(terranSieged) + releaseMarginTiles)
  }

  /** Past the pack leash: the straggler rejoins instead of dressing. */
  private def farFromPack(unit: FriendlyUnitInfo): Boolean =
    unit.squad.exists(squad => {
      val pack = if (unit.flying) squad.centroidAir else squad.centroidGround
      unit.pixelDistanceCenter(pack) * Maff.inv32 > KiteProfiles.forUnit(unit).packBandTiles
    })

  /**
   * Pack fight latch (sight hysteresis shape): one fighting mate holds
   * the whole blade line out of the dress until every blade stands
   * clear - the release band absorbs the kill-edge flicker the way the
   * dress latch absorbs sight flicker.
   */
  private val packFightLatch = new Latch

  private def packFighting(unit: FriendlyUnitInfo): Boolean = {
    val mates = unit.squad.map(_.units.toSeq).getOrElse(Seq(unit))
    packFightLatch(
      unit.id,
      fires    = mates.exists(mateFights),
      releases = mates.forall(mateClear))
  }

  private def mateFights(mate: FriendlyUnitInfo): Boolean =
    packMateFights(
      fired             = mate.cooldownLeft > 0,
      engagedUpon       = mate.matchups.engagedUpon,
      hasHittable       = mate.matchups.targetsInRange.nonEmpty,
      hasThreatInRange  = mate.matchups.threatsInRange.nonEmpty,
      nearestFoeTiles   = Maff.minBy(mate.matchups.threats.view.filter(_.likelyStillThere))(
        mate.pixelDistanceEdge(_))
        .map(mate.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity))

  private def mateClear(mate: FriendlyUnitInfo): Boolean =
    packClear(
      fired             = mate.cooldownLeft > 0,
      engagedUpon       = mate.matchups.engagedUpon,
      hasHittable       = mate.matchups.targetsInRange.nonEmpty,
      hasThreatInRange  = mate.matchups.threatsInRange.nonEmpty,
      nearestFoeTiles   = Maff.minBy(mate.matchups.threats.view.filter(_.likelyStillThere))(
        mate.pixelDistanceEdge(_))
        .map(mate.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity))

  /** No pack, no line: warriors without another living warrior beside them. */
  private def isLone(unit: FriendlyUnitInfo): Boolean =
    ! unit.squad.exists(_.units.exists(o => o.id != unit.id && o.alive && o.unitClass.isWarrior))
}
