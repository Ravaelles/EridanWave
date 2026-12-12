package Micro.Actions.Combat.Decisioning.Combat.Dress

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineBack
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineVerdict
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import Micro.Actions.Combat.Decisioning.Formation.{OverwhelminglyStronger, VanguardSnapshot}
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.SquadState
import Tactic.Squads.MarchOrders
import Utilities.Latch

/**
 * Dress snapshot (owner order): one read of the line - the
 * snapshot, the verdicts over it and the gates over them.
 * Pure reads where the inputs are plain, thin seams where the
 * field is live; latches hold the flicker. Decides nothing
 * the legs may not re-derive: rally, adjust and dress walk
 * this vintage instead of rescanning it (DIP).
 */
object DressSnapshot {

  /**
   * Nearest tracked enemy warrior (game seam for the steps below): a tracked
   * foe is enough - the line aligns the moment the enemy is tracked, never
   * only once it walks into sight. Sight-gated readers keep their own
   * visible-only seam below - dressing forward stays a sighted act,
   * falling back to the pack never was one.
   */
  def nearestDetectedFoe(unit: FriendlyUnitInfo): Option[UnitInfo] = {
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
  def foeCentroid(unit: FriendlyUnitInfo): Option[Pixel] = {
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
  def lineSnapshot(unit: FriendlyUnitInfo): Option[(VanguardSnapshot, Pixel, Double, Double)] = {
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
  def vanguardVerdict(unit: FriendlyUnitInfo): Option[(Pixel, Double, Double)] =
    lineSnapshot(unit).collect {
      case (snap, centroid, own, avg) if AdjustLineVerdict.appliesYield(snap, AdjustLineBack.vanguardGateTiles) => (centroid, own, avg)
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
    nearestMeleeTiles > ApproachEnemyFormation.packContactTiles
  }

  /** Nearest living warrior mate (thin read for the rally below). */
  def rallyMate(unit: FriendlyUnitInfo): Option[UnitInfo] =
    Maff.minBy(unit.squad.map(_.units.filter(u =>
      u.alive && u.id != unit.id && u.unitClass.isWarrior)).getOrElse(Seq.empty))(
      unit.pixelDistanceCenter(_))

  /** Safe to rally (thin read for the rally below): no tracked foe
    * able to attack inside six tiles past its own range. */
  def rallySafe(unit: FriendlyUnitInfo): Boolean =
    unit.matchups.threats.view.filter(_.likelyStillThere).forall(t =>
      ! AdjustLineVerdict.threatensWithMargin(unit.pixelDistanceEdge(t) * Maff.inv32, t.pixelRangeAgainst(unit) * Maff.inv32))

  /** Rally-eligible (thin read for the gate below): safe and alone
    * with a latched walk - the march flap parks these hulls standing. */
  def rallyEligible(unit: FriendlyUnitInfo): Boolean =
    rallyMate(unit).exists(mate =>
      AdjustLineVerdict.rallyLatched(unit.id, rallySafe(unit), unit.pixelDistanceCenter(mate) * Maff.inv32))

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
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).exists(_ <= ApproachEnemyFormation.formationRangeTiles(terranSieged))
  }

  /**
   * Drill approach (owner order): a drilling pack dresses toward a
   * tracked foe past the dress latch - slots own the approach march
   * instead of the terminus walk, so the line arrives formed instead
   * of as a terminus blob. Blind packs keep the march: with no tracked
   * foe there is no arc to dress on. Same vintage as the latch below.
   */
  def dressesDrillApproach(dressLatched: Boolean, drilling: Boolean, trackedFoe: Boolean): Boolean =
    // AB-no-drill-approach (temporary): drill-approach disabled for the
    // 4+3Zeal + 16v16 A/B, reverted or kept by its verdict.
    dressLatched

  /** Cooling formation bar, in cooldown frames (owner order,
    * 15Drag_v_16Drag): a ranged hull this cooling belongs in its slot,
    * never in a duel it cannot shoot - the line volleys, cools home,
    * and volleys again instead of dueling empty. */
  val formationCooldownFrames: Int = 15

  /**
   * Cooling formation (pure flags for the suite, owner order): a dragoon
   * with an emptying gun and a live non-masonry duel dresses whatever
   * the pack does - the slot is the only place for a gun that cannot
   * answer, and masonry never earns a walk home. Single predicate so
   * every reader gates on one verdict instead of disagreeing about it.
   */
  def coolsInFormation(isDragoon: Boolean, cooldownLeft: Int, hasLiveDuel: Boolean): Boolean =
    isDragoon && cooldownLeft >= formationCooldownFrames && hasLiveDuel

  /**
   * Formation gate (shared with the Hunt stage): the dressed line owns
   * outranged frames, so a ghost hunt never walks it out of formation.
   */
  def eligible(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! unit.unitClass.isWarrior || ! unit.canMove) return false
    if (unit.agent.isScout) return false
    // Lone warriors duel, never dress: with no pack there are no slots
    // to hold, and holding hands the chaser a free walk-in to our wall.
    if (isLone(unit)) return false
    // Retreats march home; visible runners stay with the duel, ghosts
    // and approachers dress instead of attack-moving at stale pixels.
    // Let them walk into the dressed line instead of meeting them
    // halfway - only a visibly fleeing target keeps its chase.
    if (combat.shouldRetreat) return false
    if (combat.shouldChase && combat.target.exists(t => t.visible && t.likelyStillThere && t.speedApproaching(unit) < 0)) return false

    // Cooling dragoons always dress (owner order, 15Drag_v_16Drag): a
    // dragoon with an emptying gun and a live non-masonry duel belongs
    // in its slot, never in a duel it cannot shoot - the line volleys,
    // cools home, and volleys again. Contact and stragglers keep their
    // gates below on purpose: a hull standing under fire donates it,
    // and the walk below already rejoins the scattered through the
    // pack instead of dressing them.
    if (coolsInFormation(
      Protoss.Dragoon(unit),
      unit.cooldownLeft,
      combat.target.exists(t => t.alive && ! t.unitClass.isBuilding))) return true

    // Hittable frames belong to the duel, contact belongs to the kite.
    if (unit.matchups.targetsInRange.nonEmpty) return false
    if (unit.matchups.threatsInRange.nonEmpty) return false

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
    if (farFromPackHeld(unit)) return false
    // The pack fights together (owner order): NObody dresses while a
    // mate fights - one hull dueling while the rest pose is a donation
    // in detail, ranged arc or not. Entry on any fight sign, release
    // only once every mate stands clear (2.0/3.5 band, no boundary
    // flap). Pre-contact approach keeps its dress: no fight sign, no
    // release.
    if (packFighting(unit)) return false
    // Dress on a seen enemy inside formation range, and hold the dress
    // past its edge: sight flicker at the boundary must not flap the
    // line between dressing and charging every other frame. A drilling
    // pack dresses toward a tracked foe past the edge - slots own the
    // approach instead of the terminus walk (UMS only; ladder keeps
    // today's march). Farther out, or blind, the march owns the walk.
    // Overwhelming lines charge as today.
    if ( ! dressesDrillApproach(dressLatched(unit), MarchOrders.isDrilling(unit), nearestDetectedFoe(unit).isDefined)) return false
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
      fires = nearestSeenFoeTiles <= ApproachEnemyFormation.formationRangeTiles(terranSieged),
      releases = nearestSeenFoeTiles > ApproachEnemyFormation.formationRangeTiles(terranSieged) + ApproachEnemyFormation.releaseMarginTiles)
  }

  /** Past the pack leash: the straggler rejoins instead of dressing. */
  def farFromPack(unit: FriendlyUnitInfo): Boolean =
    unit.squad.exists(squad => {
      val pack = if (unit.flying) squad.centroidAir else squad.centroidGround
      unit.pixelDistanceCenter(pack) * Maff.inv32 > KiteProfiles.forUnit(unit).packBandTiles
    })

  /** Rejoin band, in tiles: the pack walk holds past the leash and
    * releases half a tile inside it - a hull breathing on the six-tile
    * leash must not trade destinations with its slot every other
    * frame. Same band shape as the rally latch, same six tiles the
    * kite leash reads. */
  val rejoinBandTiles: Double = 1.0

  private val packRejoinLatch = new Latch

  /**
   * Latched straggler read (per-unit state): past the leash the hull
   * rejoins the centroid, inside the band it dresses - the walk
   * commits instead of flapping pack<->slot on centroid breathing.
   * The pure farFromPack above stays for readers that decide; this
   * holds the feet.
   */
  def farFromPackHeld(unitId: Int, distTiles: Double, bandTiles: Double): Boolean =
    packRejoinLatch(
      unitId,
      fires    = distTiles > bandTiles + rejoinBandTiles / 2,
      releases = distTiles < bandTiles - rejoinBandTiles / 2,
      initial  = distTiles > bandTiles)

  /** Latched straggler read over the live pack (thin seam): one
    * vintage for the gate below and the walk beside it, so the two
    * never disagree about whose feet these are. */
  def farFromPackHeld(unit: FriendlyUnitInfo): Boolean =
    unit.squad.exists(squad => {
      val pack = if (unit.flying) squad.centroidAir else squad.centroidGround
      farFromPackHeld(unit.id, unit.pixelDistanceCenter(pack) * Maff.inv32, KiteProfiles.forUnit(unit).packBandTiles)
    })

  /**
   * Pack fight latch (sight hysteresis shape): one fighting mate holds
   * the whole blade line out of the dress until every blade stands
   * clear - the release band absorbs the kill-edge flicker the way the
   * dress latch absorbs sight flicker.
   */
  private val packFightLatch = new Latch

  def packFighting(unit: FriendlyUnitInfo): Boolean = {
    val mates = unit.squad.map(_.units.toSeq).getOrElse(Seq(unit))
    packFightLatch(
      unit.id,
      fires    = mates.exists(mateFights),
      releases = mates.forall(mateClear))
  }

  def mateFights(mate: FriendlyUnitInfo): Boolean =
    ApproachEnemyFormation.packMateFights(
      fired             = mate.cooldownLeft > 0,
      engagedUpon       = mate.matchups.engagedUpon,
      hasHittable       = mate.matchups.targetsInRange.nonEmpty,
      hasThreatInRange  = mate.matchups.threatsInRange.nonEmpty,
      nearestFoeTiles   = Maff.minBy(mate.matchups.threats.view.filter(_.likelyStillThere))(
        mate.pixelDistanceEdge(_))
        .map(mate.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity))

  def mateClear(mate: FriendlyUnitInfo): Boolean =
    ApproachEnemyFormation.packClear(
      fired             = mate.cooldownLeft > 0,
      engagedUpon       = mate.matchups.engagedUpon,
      hasHittable       = mate.matchups.targetsInRange.nonEmpty,
      hasThreatInRange  = mate.matchups.threatsInRange.nonEmpty,
      nearestFoeTiles   = Maff.minBy(mate.matchups.threats.view.filter(_.likelyStillThere))(
        mate.pixelDistanceEdge(_))
        .map(mate.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity))

  /** No pack, no line: warriors without another living warrior beside them. */
  def isLone(unit: FriendlyUnitInfo): Boolean =
    ! unit.squad.exists(_.units.exists(o => o.id != unit.id && o.alive && o.unitClass.isWarrior))
}
