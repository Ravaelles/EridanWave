package Micro.Actions.Combat.Decisioning.Combat.Dress
import Micro.Actions.Combat.Decisioning.Combat.Combat

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyDiscipline
import Micro.Actions.Combat.Decisioning.Formation.AdjustLine
import Micro.Actions.Combat.Decisioning.Formation.OverwhelminglyStronger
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
   * Dress step, in tiles: walk to a slot only this near - anything
   * farther means the formation moved on without this hull, and
   * chasing it strings the line out instead of dressing it. The rally
   * owns stragglers past the leash; inside it the hull holds.
   */
  val dressStepTiles: Double = 2.0

  /**
   * Formation distance, in tiles (owner order): dress the line once a
   * seen enemy stands inside it - fifteen against Terran siege tanks
   * (their shells outrange the line), twelve against everyone else.
   * Farther out the march owns the walk.
   */
  def formationRangeTiles(terranSieged: Boolean): Double =
    if (terranSieged) 15.0 else 12.0

  /**
   * Metronome advance, in tiles, inside a move window each cycle: the
   * held line steps together toward the nearest known enemy instead of
   * freezing in place - a dressed line that never advances parks the
   * map. Every warrior steps, ranged included: outranged frames belong
   * to the formation, and with no hittable target and no contact there
   * is no volley to donate - standing still only trades the map for
   * nothing. The window re-issues the step until the hull actually
   * moves (a single step frame after holds never executes - the
   * order-change skips movement), so the line walks instead of
   * twitching. The duel takes over the moment anything is hittable or
   * in contact, so the steps never walk a gun into blades.
   */
  val advanceEveryFrames: Int = 20
  val advanceWindowFrames: Int = 8
  val advanceStepTiles: Double = 0.85

  /**
   * Far stride, in tiles: while the nearest seen enemy stands more than
   * this past our reach the dressed line closes toward the edge instead
   * of dressing in place - a twelve-tile dress range with a sub-tile
   * step parks the line out of range for hundreds of frames while both
   * mirrors wait. The stride covers the excess past a one-tile edge
   * margin in a single synchronized step (capped), so the line arrives
   * instead of creeping: still one step per window, never a sprint, so
   * the line advances together and the trickle stays buried. Inside
   * the band the dress step resumes and the edge belongs to the duel.
   * The stride runs only while nobody fights: once anyone is in contact
   * the dress pace resumes, so late hulls never walk into a started
   * fight one by one.
   */
  val farStrideExcessTiles: Double = 2.0
  val farStrideTiles: Double = 3.0

  /**
   * Stall nudge, in tiles: a dressed hull that has not changed position
   * in this many frames steps forward instead of holding forever. The
   * back line's window steps die in the order-change skip, so without
   * the nudge the far hulls pose while the near ones walk. Self-limiting
   * (a stepped hull moves, so the nudge sleeps until the next stall) -
   * no latch, no flap band.
   */
  val stallFrames: Int = 4
  val stallStepTiles: Double = 1.5

  /** Stale-hold break (owner order): shields this fresh never park. */
  val staleHoldShieldWound: Int = 4

  /** Stale-hold break (owner order): combat eval at least this far ahead never parks. */
  val staleHoldConfidence11: Double = 0.3

  /** Stale-hold break, in frames: only a hold this still gets broken, never every frame. */
  val staleHoldFrames: Int = 2

  /**
   * Stale-hold break (pure flags for the suite): a hull with barely
   * scratched shields or a winning eval breaks a stale formation
   * hold and keeps marching - a fresh/winning line never poses.
   */
  def breaksStaleHold(shieldWound: Int, confidence11: Double, stillFrames: Int): Boolean =
    (shieldWound <= staleHoldShieldWound || confidence11 >= staleHoldConfidence11) && stillFrames >= staleHoldFrames

  /**
   * Nearest seen enemy warrior (game seam for the steps below): visible
   * foes only - blind hulls hold, never walk at ghosts. The eligible gate
   * already requires a seen foe inside the dress range, so this always
   * finds one on the reachable path; None means hold.
   */
  private def nearestKnownFoe(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.visible && t.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_))
  }

  /**
   * Nearest tracked enemy warrior (game seam for the steps below):
   * seen or remembered - the line aligns the moment the enemy is
   * tracked, never only once it walks into sight. The squad's own
   * geometry (median/min/rear gaps) already draws on the same tracked
   * positions; the fallback leg finally reads them too. Sight-gated
   * readers (the dress metronome, the dress latch) keep their own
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
      unit.pixelDistanceEdge(t) <= AdjustLine.anchorTiles * 32.0).map(_.pixel).toSeq
    if (foes.isEmpty) None else Some(Maff.centroid(foes))
  }

  /**
   * Vanguard verdict (one shared read for the fallback leg and the
   * attack leash): Pending drill, a tracked foe inside the twenty-tile
   * anchor, and this hull ahead of its squad average past tolerance -
   * unless the hull outranges its foe and outguns the duel half again
   * (owner order): a won trade plants and shoots, only open duels
   * dress. Advancing packs keep the verdict for fighting hulls.
   * Returns the foe centroid plus the own gap and the pack average
   * the step below walks to - one predicate so the fallback, the
   * leash and the ledger never disagree about who the vanguard is.
   */
  private def vanguardVerdict(unit: FriendlyUnitInfo): Option[(Pixel, Double, Double)] = {
    if ( ! unit.unitClass.isWarrior || ! unit.canMove) return None

    // Vanguard fallback owns the duel's approach (owner order): while
    // the line forms, the drill owns every frame; once it marches, a
    // hull already fighting ahead of it still falls back instead of
    // dueling alone while the rear advances. A packed line fights as
    // one - the leash reads the same verdict, so nobody disagrees
    // about who the vanguard is.
    val drilling = unit.squad.exists(squad => SquadState.update(squad, With.frame) == SquadState.FormationPending)
    val fightingAhead = unit.matchups.targetsInRange.nonEmpty || unit.matchups.engagedUpon
    if ( ! drilling && ! fightingAhead) return None

    val mates = unit.squad.map(_.units.filter(u => u.alive && u.unitClass.isWarrior)).getOrElse(Seq.empty)
    if (mates.size < 2) return None

    nearestDetectedFoe(unit) match {
      case None => None
      case Some(foe) =>
        // Outnumbered line holds (owner order): a pack forty percent
        // stronger with a sturdy hull never dresses its vanguard back -
        // the Attack/AdjustLine flap every other frame trades a won line
        // for footwork. Same skim the push below reads, computed once.
        val (wallUs, wallFoe) =
          Tactic.Squads.Decisions.MarchDress.localSkim(unit, With.units.ours.view)
        if (AdjustLine.holdsOutnumbered(wallUs, wallFoe, unit.totalHealth)) return None

        // Winning duels plant (owner order): a longer gun billing this
        // foe at three-to-two never yields the line - the fallback would
        // donate a won trade one step at a time. The leash reads the same
        // verdict, so the volley flows instead of standing down.
        if (AdjustLine.outranges(unit.pixelRangeAgainst(foe), foe.pixelRangeAgainst(unit)) &&
          AdjustLine.standsWinning(unit.totalHealth, foe.totalHealth, unit.dpfOnNextHitAgainst(foe), foe.dpfOnNextHitAgainst(unit))) return None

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
        if ( ! AdjustLine.inAnchorReach(own)) return None

        val gaps = mates.map(m => m.pixelDistanceCenter(centroid) * Maff.inv32)
        val avg = gaps.sum / gaps.size

        Some((centroid, own, avg))
    }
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
    if ( ! AdjustLine.outranges(unit.pixelRangeAgainst(foe), foe.pixelRangeAgainst(unit))) return false

    if ( ! AdjustLine.standsWinning(unit.totalHealth, foe.totalHealth, unit.dpfOnNextHitAgainst(foe), foe.dpfOnNextHitAgainst(unit))) return false

    val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    nearestMeleeTiles > packContactTiles
  }

  /**
   * AdjustLine seam (owner order: never pose ahead of the pack): a hull
   * ahead of the average walks straight back to average-minus-tolerance
   * instead of dueling alone. Shared by engage()'s first claim and the
   * Formation behavior so both draw the same line.
   */
  def adjustLine(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    vanguardVerdict(unit) match {
      case None => false
      case Some((foe, own, avg)) =>
        // Loaded volleys plant first (owner order, ZDLH stand-off):
        // stepping a loaded gun out of its own firing solution donates
        // the volley for footwork. The duel owns the frame instead.
        if (VolleyDiscipline.shouldVolley(
          retreating = false,
          unit.cooldownLeft,
          unit.matchups.targetsInRange.nonEmpty)) return false
        val stepped = unit.pixel.project(foe, AdjustLine.vanguardStep(own, avg) * 32.0).walkablePixel
        unit.agent.decision.set(stepped)
        combat.maneuvers.move()
        unit.agent.act("AdjustLine")

        true
    }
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

    // AdjustLine (owner order: never pose ahead of the pack): while the
    // line is still forming, a hull standing ahead of its squad average
    // walks back to average-minus-tolerance instead of dueling alone -
    // the alternative is exactly the donated vanguard we keep burying.
    if (adjustLine(unit, combat)) return true

    unit.agent.act("Dress")
    // Dragoon screen (owner order, mirror of the Zealot leash): guns
    // never enter contact before the blades - the metronome below steps
    // everyone equally, so without this the dragoons out-march their
    // zealots and meet the enemy alone. Holds only the approach; own
    // contact and a joined pack stay free and keep their steps.
    val screened = Tactic.Squads.MarchOrders.dragoonScreenHolds(unit)
    // Metronome window (owner order): frames 0-8 of every 20-frame
    // cycle each warrior steps 0.85 tiles at the nearest seen enemy,
    // staggered by id so the line walks without reissuing every order
    // on the same frame. Blind hulls hold (no seen foe, no step).
    if ((With.frame + unit.id) % advanceEveryFrames <= advanceWindowFrames) {
      nearestKnownFoe(unit).foreach { foe =>
        val hot = unit.matchups.targetsInRange.nonEmpty || unit.matchups.threatsInRange.nonEmpty ||
          unit.squad.exists(s => SquadState.medianContact(s, With.frame))
        val gap = unit.pixelDistanceEdge(foe) * Maff.inv32
        val excess = gap - unit.pixelRangeAgainst(foe) * Maff.inv32
        val stride = if (! hot && excess > farStrideExcessTiles) math.min(excess - 1.0, farStrideTiles) else advanceStepTiles
        // Screened guns walk with the line: the clamp stops the stride
        // a tile past gun range instead of freezing the hull, so the
        // screen still owns the contact entry and nothing else.
        val clamped = screenedStride(screened, stride, gap, unit.pixelRangeAgainst(foe) * Maff.inv32)
        if (clamped > 0 && stepAt(unit, combat, foe, clamped, "DressAdvance")) return true
      }
    }
    // Nearby slots are walked to, never the far goal: chasing a
    // formation across the map strings the line out instead of
    // dressing it. A slot past the leash means the pack moved on
    // without this hull: hold, the rally owns stragglers. Slotless
    // hulls hold where they stand.
    unit.formationEngage.flatMap(_(unit)) match {
      case Some(slot) if unit.pixelDistanceCenter(slot) * Maff.inv32 <= dressStepTiles =>
        unit.agent.decision.set(slot)
        combat.maneuvers.move()

        true
      case _ =>
        // Stall nudge (owner order): a dressed hull with a Formation
        // order that stood still for four frames steps 1.5 tiles at
        // the nearest seen enemy instead of holding forever - the back
        // line's window steps die in the order-change skip, so without
        // the nudge the far hulls pose while the near ones walk. Reads
        // the per-frame position memory (a moved-and-returned hull counts
        // as moved); self-limiting, no latch. Screened guns clamp the
        // nudge past gun range instead of skipping it: a step past the
        // blades is still past the blades, but the walk to the screen
        // line is free. Fresh or winning hulls break the stall early
        // instead of posing through it.
        val stallThreshold =
          if (breaksStaleHold(unit.shieldWound, unit.confidence11, unit.lastChangedPosition)) staleHoldFrames
          else stallFrames
        if (unit.lastChangedPosition >= stallThreshold) {
          nearestKnownFoe(unit).foreach { foe =>
            val gap = unit.pixelDistanceEdge(foe) * Maff.inv32
            val clamped = screenedStride(screened, stallStepTiles, gap, unit.pixelRangeAgainst(foe) * Maff.inv32)
            if (clamped > 0 && stepAt(unit, combat, foe, clamped, "DressAdvance")) return true
          }
        }
        // Explicit hold, not the stationary skip: a standing hull keeps
        // whatever order it already holds (map attack-moves, stale
        // marches), so the freeze must own the order outright - one
        // hold through the door (MoveHold), never a bypass-then-hold
        // double.
        Commander.hold(unit)

        true
    }
  }

  /**
   * One dress step (shared by the metronome and the stall nudge): walk
   * the given tiles at the foe, sign the act, claim the frame. The
   * two callers used to inline the same five lines with different
   * strides - one helper now, so the step can never disagree with
   * itself about direction, walkability or the claim.
   */
  private def stepAt(unit: FriendlyUnitInfo, combat: Combat, foe: UnitInfo, strideTiles: Double, act: String): Boolean = {
    val stepped = unit.pixel.project(foe.pixel, strideTiles * 32.0).walkablePixel
    unit.agent.decision.set(stepped)
    combat.maneuvers.move()
    unit.agent.act(act)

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
