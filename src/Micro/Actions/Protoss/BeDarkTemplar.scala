package Micro.Actions.Protoss

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.Combat
import Micro.Actions.Protoss.DarkTemplar.{DTAvoidCannon, DarkTemplarEvade}
import Micro.Agency.{Commander, UnitBehavior}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets
import Utilities.Time.Seconds
import Utilities.?

object BeDarkTemplar extends Action with UnitBehavior {

  /**
   * Safe engagement floor vs completed statics, in edge tiles (owner
   * order): a Dark Templar engages clear targets while standing at
   * least this far from every completed Photon Cannon / Sunken
   * Colony. Cannon range is 7 and sunken 6, so 7.5 keeps the hull
   * outside every shot while still reaching workers that generic
   * Combat would flee from (it sees the static as a threat and
   * walks away long before the DT is actually in danger).
   */
  val cannonSafeTiles: Double = 7.5

  def mayEngagePastStatic(nearestStaticTiles: Double): Boolean =
    nearestStaticTiles >= cannonSafeTiles

  /**
   * Shellable completed building (pure flags for the suite;
   * owner order 2026-12-27): Dark Templars never shell a Protoss
   * Forge on the general pick - warp-in Photon Cannons outrank it
   * in the shelling pick, and a finished Forge is not a raid
   * target at all (swings spent on masonry while the cannon that
   * answers the raid completes next door are wasted). The early
   * ladder (2026-12-28) deliberately re-admits the Forge as tier
   * 1 before nine minutes only. Unfinished shells of any kind
   * are not general shelling picks (the cannon snipe leg owns
   * unfinished cannons; early tier pools admit unfinished
   * essential buildings by the same order).
   */
  def shellableBuilding(complete: Boolean, isForge: Boolean): Boolean =
    complete && ! isForge

  /** Early-game shelling window (owner order 2026-12-28): before
    * nine minutes, DTs attack ONLY the detection ladder -
    * Photon Cannon, then Forge, then Observatory, then Robotics
    * Facility - and only after those, workers and finally the
    * Nexus/other bases. Pylons, shield batteries and other early
    * masonry are explicitly not targets (PurpleWave trace:
    * Engage/Approach oscillation after a DTBuildingShell claim
    * on an early pylon). */
  val earlyShellingFrameLimit: Int = 9 * 60 * 24

  def earlyGame(frame: Int): Boolean =
    frame < earlyShellingFrameLimit

  /** Essential-building tier (pure flags for the suite): 0 photon
    * cannon, 1 forge, 2 observatory, 3 robotics facility, -1
    * everything else. */
  def earlyShellingTier(isPhotonCannon: Boolean, isForge: Boolean, isObservatory: Boolean, isRoboticsFacility: Boolean): Int =
    if (isPhotonCannon) 0
    else if (isForge) 1
    else if (isObservatory) 2
    else if (isRoboticsFacility) 3
    else -1

  /** Early DT target eligibility (pure flags for the suite):
    * non-DTs, late game, and non-buildings always pass; early
    * buildings pass only on the essential ladder. */
  def dtTargetEligibleEarly(isDarkTemplar: Boolean, frame: Int, isBuilding: Boolean, earlyTier: Int): Boolean =
    ! isDarkTemplar || ! earlyGame(frame) || ! isBuilding || earlyTier >= 0

  /** Tier of a unit (seam): class-match flags into the kernel. */
  def earlyTierOf(t: UnitInfo): Int =
    earlyShellingTier(Protoss.PhotonCannon(t), Protoss.Forge(t), Protoss.Observatory(t), Protoss.RoboticsFacility(t))

  /** Shelling claim radius, in edge tiles (owner order
    * 2026-12-28, PurpleWave DT 196 trace: after the mineral kills
    * at the enemy main the blade walked BACK toward the enemy
    * natural to shell its nearest building while attackable
    * buildings stood at its feet - the shelling pick was gated on
    * raid-terminus arrival and unbounded in distance). A shellable
    * building this close is claimed from wherever the blade is;
    * past it, only the arrived-at-terminus pick marches. */
  val shellingClaimTiles: Double = 12.0

  /** Shelling-claim kernel (pure numbers for the suite): arrived
    * at the raid terminus, or a sensible building within reach -
    * either way the nearest such building is the claim. */
  def shellingClaimApplies(arrivedAtTerminus: Boolean, nearestShellableTiles: Double): Boolean =
    arrivedAtTerminus || nearestShellableTiles <= shellingClaimTiles

  /**
   * Worker-swing cooldown line (owner order): at or below this many
   * frames of weapon cooldown, a worker in weapon range is the
   * DT's overriding target - ahead of mines, statics and every
   * other pick, with no detector or cannon-distance gate: the
   * swing is ready now, take the worker kill.
   */
  val workerSwingCooldown: Int = 5

  def workerSwingReady(cooldownLeft: Int): Boolean =
    cooldownLeft <= workerSwingCooldown

  /** Worker-swing-first kernel (pure flags for the suite,
    * owner order 2027-01-02): a ready blade with a swingable
    * worker already in weapon reach swings before the
    * detector-building snipe (which sat above the swing and
    * starved it - trace f8912-9011). */
  def workerSwingFirstApplies(swingReady: Boolean, workerInRange: Boolean): Boolean =
    swingReady && workerInRange

  /** Detector-building rank (pure flags for the suite, owner
    * order 2026-12-30): Missile Turret first, Comsat Station
    * second, everything else last. */
  def detectorBuildingRank(isMissileTurret: Boolean, isComsat: Boolean): Int =
    if (isMissileTurret) 0 else if (isComsat) 1 else 2

  /** Detector-building pick (pure (id, rank, edgePx) triples
    * for the suite): lowest rank, then nearest edge. */
  def bestDetectorBuilding(candidates: Seq[(Int, Int, Double)]): Option[Int] =
    candidates.sortBy(c => (c._2, c._3)).headOption.map(_._1)

  /** PvT combat-focus radius, in edge tiles (owner order
    * 2027-01-01): inside this of the blade, enemy workers,
    * tanks and bunkers outrank ordinary buildings. */
  val pvtFocusTiles: Double = 4.0

  /** PvT focus kernel (pure flags/numbers for the suite). */
  def pvtFocusApplies(enemyIsTerran: Boolean, nearestFocusTiles: Double): Boolean =
    enemyIsTerran && nearestFocusTiles <= pvtFocusTiles

  /**
   * BW-reachable melee read (pure pixels for the suite, review fix
   * 2026-12-26, BetaStar trace: a blade at the third base swung at
   * a worker across a mineral tile for ~1400 frames): our edge-range
   * math says "in range" through the mineral, but Brood War melee
   * connects on CENTER distance against radii plus weapon reach -
   * through-mineral targets whiff forever while the claim loop
   * re-fires every ready cycle. Swing legs require center reach.
   */
  def meleeReachable(centerDistPx: Double, rangePx: Double, ownDimMax: Int, targetDimMax: Int): Boolean =
    Combat.meleeReachable(centerDistPx, rangePx, ownDimMax, targetDimMax)

  /** Swingable seam: target actually connectable this frame. */
  private def swingable(unit: FriendlyUnitInfo, target: UnitInfo): Boolean =
    meleeReachable(
      centerDistPx = unit.pixelDistanceCenter(target.pixel),
      rangePx = unit.pixelRangeAgainst(target),
      ownDimMax = unit.unitClass.dimensionMax,
      targetDimMax = target.unitClass.dimensionMax)

  /**
   * Claim helper (legs only): register the target, log the leg's
   * own name, and issue the attack order only when the hull is not
   * already ordered onto it. Re-claiming every ready cycle starved
   * Combat's tile-path movement (the mineral-pocket shuffle above);
   * Combat owns the follow-through chase from the first claim.
   */
  /** Swingable worker already in weapon reach (seam for the
    * swing-first rule): same pool the worker swing leg below
    * claims from, read as the pre-snipe gate. */
  private def swingableWorkerInRange(unit: FriendlyUnitInfo): Option[UnitInfo] =
    pickTarget(unit, unit.matchups.targetsInRange.view.filter(t =>
      t.isWorker && AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t) && swingable(unit, t)).toSeq)

  private def claimAttack(unit: FriendlyUnitInfo, target: UnitInfo, label: String): Unit = {
    unit.agent.toAttack = Some(target)
    unit.agent.act(label)
    if ( ! unit.orderTarget.contains(target)) Commander.attack(unit)
  }

  /** Terminus-arrival tolerance, in center tiles (owner order
    * 2026-12-23, MegaBot trace): inside this of the raid terminus
    * the blade counts as arrived instead of dressing on the exact
    * pixel forever. */
  val terminusArriveTiles: Double = 0.4

  /** Arrived-at-terminus read (pure tiles for the suite). */
  def arrivedAtTerminus(distTiles: Double): Boolean =
    distTiles <= terminusArriveTiles

  /** Latch release band, in center tiles (review fix): the latched
    * arrival holds while the blade works the base around its
    * terminus, but past this distance the latch drops - a DT that
    * arrived, got recalled or fled home, and is re-sent to the same
    * base (identical terminus pixel) must walk in again instead of
    * counting as arrived anywhere on the map. */
  val terminusReleaseTiles: Double = 12.0

  /** Latch-release read (pure tiles for the suite). */
  def terminusLatchReleases(distTiles: Double): Boolean =
    distTiles > terminusReleaseTiles

  /** Deconflicted pick (pure for the suite): the weakest candidate
    * no mate has already claimed wins; when every candidate is
    * claimed, the weakest claimed one still wins. Two DTs picking
    * the same weakest worker in lockstep body-block each other at
    * its pixel and neither lands a swing (BetaStar trace: chains
    * identical frame-for-frame, then ~1400 frames of nothing). */
  def pickByHealthSkippingMateTargets[T](candidates: Seq[T], mateTargeted: T => Boolean, health: T => Int): Option[T] =
    Maff.minBy(candidates)(c => (mateTargeted(c), health(c)))

  /** Target pick seam: candidates minus mate claims (other DTs'
    * presumptive targets), weakest first. */
  private def pickTarget(unit: FriendlyUnitInfo, candidates: Seq[UnitInfo]): Option[UnitInfo] = {
    val mateTargets = With.units.ours.view
      .filter(u => u.alive && Protoss.DarkTemplar(u) && u.id != unit.id)
      .flatMap(_.presumptiveTarget).map(_.id).toSet
    pickByHealthSkippingMateTargets(candidates, (c: UnitInfo) => mateTargets.contains(c.id), (c: UnitInfo) => c.totalHealth)
  }

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.DarkTemplar(unit)

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    // Entry-credit removal (owner order 2026-12-27, BetaStar trace
    // f13776: bare "BeDarkTemplar" chains with no leg named - the
    // same self-perpetuating credit as DuelCommit's): Action.act
    // credits the brain class at entry; declined frames must not
    // leave it in the chain. Every claiming leg below re-acts with
    // its concrete leg label (claimAttack/fleeAway/snipe acts), so
    // removing the entry credit here keeps chains honest: a frame
    // this brain owns always names the leg that owns it.
    val creditIdx = unit.agent.actions.lastIndexOf("BeDarkTemplar")
    if (creditIdx >= 0) unit.agent.actions.remove(creditIdx)
    if (unit.agent.actionLog.lastOption.exists { case (f, label) => f == Lifecycle.With.frame && label == "BeDarkTemplar" }) {
      unit.agent.actionLog = unit.agent.actionLog.dropRight(1)
    }

    // Scanner sweep outranks everything (owner order
    // 2026-12-31, Iron trace f9455: Fight(No)/
    // DTDetectorBuilding - the blade shelled the detector
    // building while a Scanner Sweep stood within ten tiles).
    // A live sweep this close unmakes the cloak: break for the
    // main base above the detector snipe, the worker swing and
    // every hunt leg below.
    if (fleeScannerSweep(unit)) return

    // Detector buildings outrank everything (owner order
    // 2026-12-30, Iron Bot trace GAME_FBCCB8F1 unit 215: the
    // blade shelled the base while a Missile Turret warped in
    // beside it, completed, revealed it, and it died - the
    // shelling legs below gate on toAttack.isEmpty, so a
    // registered building target blinded the raid to the
    // rising turret). This leg runs first and ungated:
    // Turret -> Comsat at 100% priority.
    // Ready swing first (owner order 2027-01-02, trace
    // f8912-9011): a cooldown-ready blade claims the swingable
    // worker in reach BEFORE the detector snipe below - the
    // snipe owns the next frame, the worker dies now. The
    // scanner flee above still outranks both.
    if (workerSwingFirstApplies(workerSwingReady(unit.cooldownLeft), workerInRange = true)) {
      swingableWorkerInRange(unit).foreach(target => claimAttack(unit, target, "DTWorkerSwing"))
      if (unit.agent.toAttack.isDefined) return
    }

    if (snipeDetectorBuilding(unit)) return

    // Detector evade preempts registered targets (review fix
    // 2027-01-01, Steamhammer trace f17666-17726: a shelling
    // claim on a sunken under an overlord gated the evade off
    // (toAttack.isEmpty) while the blade walked into the guns
    // and died). The evade's own gates (lone-detector hold,
    // ground-truth reveal) still bound when it fires; fleeing
    // drops the target. Runs before the worker swing.
    if (evadeDetector(unit)) return
    if (detectedRetreat(unit)) return

    // Shelling pools hoisted (owner order 2026-12-28): computed
    // once per perform while no target is registered - the
    // shelling leg below reuses them. Empty pools when a target
    // is already registered (the consumer gates on
    // toAttack.isEmpty, so the pools are never read stale).
    val shellCannons   = if (unit.agent.toAttack.isEmpty) completedCannonsNear(unit) else Seq.empty
    val shellDetectors = if (unit.agent.toAttack.isEmpty) detectorPool(unit) else Seq.empty
    def shellable(t: UnitInfo): Boolean =
      AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t) &&
        ! cannonProtected(unit, t, shellCannons) && ! coveredByDetector(unit, t, shellDetectors)
    // Worker priority first (owner order): weakest worker already in
    // weapon reach while the swing is nearly ready. Claiming here
    // also holds the mine snipe and cannon-safe legs below off this
    // frame (both check agent.toAttack). Standing rule (clarified
    // 2026-12-28): a ready swing at workers/combat units in range
    // is ALWAYS allowed - the early detection ladder below gates
    // only BUILDING attacks, never the worker swing.
    if (workerSwingReady(unit.cooldownLeft)) {
      pickTarget(unit, unit.matchups.targetsInRange.view.filter(t =>
        t.isWorker && AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t) && swingable(unit, t)).toSeq)
        .foreach(target => claimAttack(unit, target, "DTWorkerSwing"))
    }

    // Detectors outrank the hunt (owner order 2026-12-24, EriWave2
    // port): a seen Templar is a dead Templar. The evade runs first
    // (latched band past detector sight, Overlord memories included),
    // then the detected retreat runs directly away from the army -
    // never homeward through the guns that found it - then exposed
    // unfinished cannons die, then completed cannons own their ring
    // (slide along it, never into reach). Skipped when the worker
    // swing above already claimed this frame's attack: the order is
    // issued, the flee owns the next frame. The lone-detector hold
    // inside DarkTemplarEvade keeps the hunt under a harmless eye.
    if (unit.agent.toAttack.isEmpty) {
      if (snipeUnfinishedCannon(unit)) return
      if (DTAvoidCannon.run(unit)) return
    }

    if (unit.agent.toAttack.isEmpty && unit.readyForAttackOrder && With.enemies.exists(_.isTerran)) {
      val mines = unit.matchups.threats.filter(Terran.SpiderMine)
      if (mines.nonEmpty) {
        val mine      = mines.minBy(_.pixelDistanceEdge(unit))
        val radius    = 96
        var snipe     = mine.orderTarget.contains(unit)
        snipe       ||= mine.pixelDistanceEdge(unit) < radius && mines.count(_.pixelDistanceEdge(mine) < radius) == 1
        snipe       &&= ! mine.effectivelyCloaked
        snipe       &&= AliveEnemyTargets.isValidTarget(mine)
        if (snipe) claimAttack(unit, mine, "DTMineSnipe")
      }
    }

    // Cannon-safe engagement (see cannonSafeTiles): take the clear
    // shot while every completed cannon/sunken is at least the safe
    // floor away - from BOTH the hull now and the target it would
    // close on (a target near a cannon drags the DT into its range
    // even when the DT itself starts outside). Inside the ring,
    // generic Combat keeps the hull out through its own flee verdict,
    // unchanged. Skipped when the mine snipe above already claimed
    // this frame's target.
    // Detector gate: a detector that can already see the DT ends the
    // outing - engage only while cloaked-or-unseen.
    if (unit.readyForAttackOrder && unit.agent.toAttack.isEmpty
      && unit.matchups.enemyDetectorDeepest.forall(_.pixelsToGetInRange(unit) > 0)) {
      val statics = unit.matchups.enemies.view.filter(e =>
        e.alive && e.complete && e.isAny(Protoss.PhotonCannon, Zerg.SunkenColony))
      def nearestStaticTilesTo(p: ProxyBwapi.UnitInfo.UnitInfo): Double =
        Maff.minBy(statics)(p.pixelDistanceEdge(_))
          .map(p.pixelDistanceEdge(_).toDouble / 32.0).getOrElse(Double.PositiveInfinity)
      if (mayEngagePastStatic(nearestStaticTilesTo(unit))) {
        pickTarget(unit, unit.matchups.targetsInRange.view.filter(t =>
          AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t) && swingable(unit, t)
            && ! t.unitClass.isBuilding && mayEngagePastStatic(nearestStaticTilesTo(t))).toSeq)
          .foreach(target => claimAttack(unit, target, "DTCannonSafe"))
      }
    }

    // Arrived at the raid terminus (owner order): within 0.4 tiles
    // of the intent terminus counts as arrived - latched per
    // terminus pixel, so chasing the building outward does not
    // re-open the dressing walk back to the exact pixel (the
    // MegaBot oscillation). From here the blade shells the base
    // itself instead of standing on the terminus: the NEAREST
    // completed enemy building in matchups (town hall included;
    // review fix - the old weakest-building pick chased a low-HP
    // pylon under construction anywhere in the zone, and
    // under-construction shells are not the base). Buildings a
    // completed cannon already covers (or a likely detector sees)
    // are struck from the list (owner order 2026-12-24, EriWave2):
    // walking to them enters the gun's reach, the ring/evade owns
    // the arrival frame, and the blade trades Approach/Retreat
    // forever - it shells the buildings outside cannon coverage
    // instead, sliding along the ring to reach them.
    // PvT combat focus (owner order 2027-01-01): workers,
    // tanks or a bunker inside four tiles outrank ordinary
    // buildings - engage them instead of shelling the depot
    // behind them. (Detector buildings keep their snipe above.)
    if (unit.agent.toAttack.isEmpty) {
      pvtFocusTarget(unit).foreach(target => claimAttack(unit, target, "DTCombatFocus"))
    }

    if (unit.agent.toAttack.isEmpty) {
      val arrived = arrivedAtRaidTerminus(unit)
      // Warp-in cannons outrank completed buildings (owner order
      // 2026-12-27): Photon Cannons under construction > Protoss
      // Forge - the Forge is never shelled at all (shellableBuilding),
      // and a known warp-in dies before any completed building.
      val warpIns = unit.matchups.enemies.view.filter(t =>
        t.alive && ! t.complete && Protoss.PhotonCannon(t) && shellable(t)).toSeq
      val completedShells = unit.matchups.enemies.view.filter(t =>
        t.alive && t.unitClass.isBuilding && shellableBuilding(t.complete, Protoss.Forge(t)) && shellable(t)).toSeq
      // Distance-bounded claim (owner order 2026-12-28): the
      // nearest shellable building to THIS hull is claimed when
      // arrived at terminus OR within shellingClaimTiles - a
      // blade standing in attackable buildings never marches
      // across the map to another base's nearest building.
      // Radius filter applies BEFORE pool selection (review
      // fix): a far warp-in/tier-0 cannon must not veto a Forge
      // or Nexus at the blade's feet.
      def inReach(t: UnitInfo): Boolean =
        shellingClaimApplies(arrived, unit.pixelDistanceEdge(t) * Maff.inv32)
      def claimNearest(candidates: Seq[UnitInfo]): Unit =
        Maff.minBy(candidates)(t => unit.pixelDistanceEdge(t))
          .foreach(target => claimAttack(unit, target, "DTBuildingShell"))
      val warpInReach = warpIns.filter(inReach)
      if (warpInReach.nonEmpty) {
        claimNearest(warpInReach)
      } else if (earlyGame(With.frame)) {
        // Early essential ladder (owner order 2026-12-28): Photon
        // Cannon -> Forge -> Observatory -> Robotics Facility,
        // nearest within the first non-empty in-reach tier; only
        // when no essential building is in reach do town halls
        // (the ladder's tail) become the pick.
        val tierPools = (0 to 3).map(tier => unit.matchups.enemies.view.filter(t =>
          t.alive && t.unitClass.isBuilding && earlyTierOf(t) == tier && shellable(t) && inReach(t)).toSeq)
        tierPools.find(_.nonEmpty) match {
          case Some(pool) => claimNearest(pool)
          case None       => claimNearest(completedShells.filter(t => t.unitClass.isTownHall && inReach(t)))
        }
      } else {
        claimNearest(completedShells.filter(inReach))
      }
    }
  }

  // ---- Detector evade / detected retreat / unfinished-cannon snipe
  // (owner order 2026-12-24, EriWave2 port; pure kernels in
  // DarkTemplarEvade, thin game seams here). ----

  private def shieldsDown(unit: FriendlyUnitInfo): Int =
    unit.unitClass.maxShields - unit.shieldPoints

  private def attackerNear(unit: FriendlyUnitInfo): Boolean =
    unit.matchups.threats.exists(t =>
      t.canAttack(unit) && unit.tileDistanceEdge(t) < DarkTemplarEvade.holdVsDetectorTiles)

  /** Shots landed (recent damage) - this tree has no BWAPI
    * isUnderAttack read; two seconds matches visibleToOpponents. */
  private def underAttackRecent(unit: FriendlyUnitInfo): Boolean =
    unit.lastUnderAttackLessThanAgo(Seconds(2)())

  /** Likely detectors owning ground: seen, or a non-visible
    * Overlord inside its fifteen-second memory. Mines are not
    * eyes; unfinished buildings do not detect yet. */
  /** PvT focus target (seam, owner order 2027-01-01):
    * nearest enemy worker, tank or bunker inside the focus
    * radius that this blade can swing at. */
  private def pvtFocusTarget(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    val foci = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && unit.canAttack(e) &&
        (e.unitClass.isWorker || Terran.SiegeTankSieged(e) || Terran.SiegeTankUnsieged(e) || Terran.Bunker(e)))
    Maff.minBy(foci)(unit.pixelDistanceEdge(_)).filter(f => pvtFocusApplies(
      enemyIsTerran = With.enemyIsTerran,
      nearestFocusTiles = unit.pixelDistanceEdge(f) * Maff.inv32))
  }

  private def detectorPool(unit: FriendlyUnitInfo): Seq[UnitInfo] =
    // Global tracked detectors (review fix 2027-01-01): the
    // battle-partitioned groupVs pool missed an overlord
    // hovering a sunken across the partition - coveredByDetector
    // then waved the shelling claim through (Steamhammer trace
    // f17666: DT died on a sunken under a visible overlord).
    With.units.enemy.view.filter(d =>
      d.unitClass.isDetector &&
        (d.likelyStillThere || (Zerg.Overlord(d) && DarkTemplarEvade.remembersOverlord(d.visible, With.framesSince(d.lastSeen), unit.shields()))) &&
        !Terran.SpiderMine(d) && !DarkTemplarEvade.isUnfinished(d.complete)).toSeq

  /**
   * Scanner-sweep flee (owner order 2026-12-31): a live enemy
   * Scanner Sweep within ten edge tiles (latched until the
   * sweep expires - see DarkTemplarEvade.scannerFleeLatched)
   * sends the blade straight home to the main base. The target
   * drops first (a stale target would drag the blade back under
   * the reveal next frame - fleeAway's shape), and the latch is
   * voted every frame, sweep or no sweep, so the release lands
   * the frame the sweep dies. Total main read (ourMain throws
   * with no bases held - BeCorsair's pattern).
   */
  /** Nearest live scanner-sweep distance in edge tiles
    * (shared by the flee leg and the Agent-level poll). */
  private def nearestSweepTiles(unit: FriendlyUnitInfo): Double =
    With.units.enemy.view
      .filter(e => Terran.SpellScannerSweep(e) && e.alive && e.likelyStillThere)
      .map(sweep => unit.pixelDistanceEdge(sweep) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  /** Scanner latch poll (review fix): voted every Agent frame
    * for every Dark Templar, like BeDetector's A5 latch polls -
    * brain-dispatch skips (AlwaysAttack claims, readiness)
    * must not freeze the latch stale. Movement still runs in
    * fleeScannerSweep below; same-frame double votes agree. */
  def pollScannerFlee(unit: FriendlyUnitInfo): Unit = {
    if ( ! Protoss.DarkTemplar(unit)) return

    DarkTemplarEvade.scannerFleeLatched(unit.id, nearestSweepTiles(unit))
  }

  /** Flee straight home (shared by the scanner flee and the
    * far-from-main detector evade): drop the target, move to
    * the main base heart (home tile fallback), always claims. */
  private def fleeHome(unit: FriendlyUnitInfo, label: String): Boolean = {
    unit.agent.toAttack = None
    unit.agent.act(label)
    val homePixel = With.geography.mainBaseOrBuilding.map(_.heart.center).getOrElse(With.geography.home.center)
    val dest = ?(homePixel.walkable, homePixel, homePixel.walkablePixel)
    unit.agent.decision.set(dest)
    Commander.move(unit)

    true
  }

  private def fleeScannerSweep(unit: FriendlyUnitInfo): Boolean = {
    if (!DarkTemplarEvade.scannerFleeLatched(unit.id, nearestSweepTiles(unit))) return false

    fleeHome(unit, "DarkTemplarScannerFlee")
  }

  private def evadeDetector(unit: FriendlyUnitInfo): Boolean = {
    // Lone detector, full shields, nothing that can punish: hold the
    // hunt instead of running - the reveal costs nothing yet.
    if (DarkTemplarEvade.shouldHoldVsDetector(shieldsDown(unit), attackerNear(unit))) return false

    // Retreat only on ground truth: proximity to a remembered eye never
    // runs the hull off - only a burning tile or shots landed mean the
    // hide is blown.
    if (!unit.tile.enemyDetected && !underAttackRecent(unit)) return false

    // Far from main the evade runs home (owner order
    // 2027-01-01): away-circles inside an enemy base keep the
    // blade under the guns that revealed it.
    val farFromMain = DarkTemplarEvade.detectorFleeHomeApplies(
      With.geography.mainBaseOrBuilding
        .map(m => unit.tile.groundTiles(m.heart).toDouble)
        .getOrElse(Double.PositiveInfinity))

    // Attackers outrank detectors: a visible enemy that can actually hit
    // us inside thirteen tiles is the run trigger, not the Overlord
    // watching it happen - flee the guns, then the eyes.
    if (Maff.minBy(unit.matchups.threats.filter(t =>
      t.visible && t.canAttack(unit) &&
        DarkTemplarEvade.shouldFleeAttacker(unit.pixelDistanceEdge(t) * Maff.inv32)))(
      unit.pixelDistanceEdge(_)).exists(attacker =>
      if (farFromMain) fleeHome(unit, "DarkTemplarEvade")
      else fleeAway(unit, attacker.pixel, "DarkTemplarEvade"))) return true

    // Latched, nearest detector only: the latch is per-unit state, so one
    // call per frame keeps it consistent. Fleeing the nearest is the
    // right move in the common single-Overlord case anyway.
    Maff.minBy(detectorPool(unit))(unit.pixelDistanceEdge(_)).exists(detector => {
      // Wounded overlord berth (owner order 2026-12-31): a
      // shield-battered blade keeps the wound-scaled bonus
      // distance from remembered overlords - the latch band
      // and the flee destination both widen by it.
      val overlordExtraTiles = if (Zerg.Overlord(detector))
        DarkTemplarEvade.overlordEvadeExtraTiles(unit.shields(), unit.woundPercentBonus(0.0, 7.0))
      else 0.0
      DarkTemplarEvade.evadeLatched(unit.id, unit.pixelDistanceEdge(detector), detector.sightPixels.toDouble, overlordExtraTiles) &&
        (if (farFromMain) fleeHome(unit, "DarkTemplarEvade")
         else fleeAway(unit, detector.pixel, "DarkTemplarEvade", overlordExtraTiles * 32.0))
    })
  }

  /**
   * Detected retreat: a revealed or shot Templar whose cloak no longer
   * protects it runs directly away from the enemy army - never toward
   * home, whose road leads through the guns that found it. The
   * lone-detector hold stays; no army in sight (an unseen eye only):
   * the safety fallback stands.
   */
  private def detectedRetreat(unit: FriendlyUnitInfo): Boolean = {
    if (!DarkTemplarEvade.shouldRetreatDetected(
      unit.tile.enemyDetected, underAttackRecent(unit), shieldsDown(unit), attackerNear(unit))) return false

    val army = unit.matchups.threats.view.filter(t => t.alive && t.unitClass.isWarrior)
    val farFromMain = DarkTemplarEvade.detectorFleeHomeApplies(
      With.geography.mainBaseOrBuilding
        .map(m => unit.tile.groundTiles(m.heart).toDouble)
        .getOrElse(Double.PositiveInfinity))
    if (army.nonEmpty && farFromMain) return fleeHome(unit, "DarkTemplarRetreat")
    if (army.nonEmpty) return fleeAway(unit, Maff.centroid(army.map(_.pixel).toSeq), "DarkTemplarRetreat")

    unit.agent.toAttack = None
    unit.agent.act("DarkTemplarRetreat")
    val dest = ?(unit.agent.safety.walkable, unit.agent.safety, unit.agent.safety.walkablePixel)
    unit.agent.decision.set(dest)
    Commander.move(unit)

    true
  }

  /**
   * Detector-building snipe (owner order 2026-12-30): nearest
   * Missile Turret first, then Comsat Station, at ANY
   * completion state - a warping turret dies before it
   * completes, a completed one is the raid's death sentence
   * either way. Mirrors snipeUnfinishedCannon's claim/move
   * split (in reach: shared claim; out of reach: walk it down
   * on a move leg). Ungated on toAttack: preempts a registered
   * shell target so the rising turret is never shelled past.
   */
  private def snipeDetectorBuilding(unit: FriendlyUnitInfo): Boolean = {
    val candidates = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && unit.canAttack(e) &&
        (Terran.MissileTurret(e) || Terran.Comsat(e))).toSeq
    bestDetectorBuilding(candidates.map(t =>
      (t.id, detectorBuildingRank(Terran.MissileTurret(t), Terran.Comsat(t)), unit.pixelDistanceEdge(t).toDouble)))
      .flatMap(id => candidates.find(_.id == id))
      .exists(target => {
        if (unit.inRangeToAttack(target)) {
          claimAttack(unit, target, "DTDetectorBuilding")
        } else {
          unit.agent.toAttack = Some(target)
          unit.agent.act("DTDetectorBuilding")
          unit.agent.decision.set(target.pixel)
          Commander.move(unit)
        }
        true
      })
  }

  /**
   * Unfinished cannon snipe (owner order, BetaStar loss): the
   * nearest EXPOSED enemy Photon Cannon not yet complete dies
   * first - exposed means the nearest COMPLETED cannon stands
   * over eight tiles from it (no live gun covers its warp), at
   * any range from this hull. A morphing shell is neither gun
   * nor eye yet, and letting it complete hands the raid's
   * ground to live detection. Completion is the BWAPI
   * isCompleted flag (`complete`) - percent arithmetic on raw
   * remaining-build-time misread warp-ins as completed guns.
   */
  private def snipeUnfinishedCannon(unit: FriendlyUnitInfo): Boolean = {
    val completedCannons = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.PhotonCannon(e) && e.complete)
    def nearestCompletedEdge(cannon: UnitInfo): Double =
      completedCannons.view.map(g => cannon.tileDistanceEdge(g))
        .foldLeft(Double.PositiveInfinity)((a, d) => math.min(a, d))
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.totalHealth >= 1 && Protoss.PhotonCannon(e) &&
        DarkTemplarEvade.isUnfinished(e.complete) &&
        DarkTemplarEvade.cannonExposed(nearestCompletedEdge(e))))(
      unit.pixelDistanceEdge(_)).exists(cannon => {
      if (unit.inRangeToAttack(cannon)) {
        // In reach: the shared claim path (register + leg label +
        // claim-once attack order), same as every other DT leg.
        claimAttack(unit, cannon, "DarkTemplarCannon")
      } else {
        // Out of reach: walk the warp-in down on a move leg - an
        // attack order here would chase through the guns covering
        // the approach the exposure test left unchecked.
        unit.agent.toAttack = Some(cannon)
        unit.agent.act("DarkTemplarCannon")
        val dest = cannon.pixel
        unit.agent.decision.set(dest)
        Commander.move(unit)
      }

      true
    })
  }

  /**
   * Run straight off a threat, dropping the target first: a stale target
   * would drag the hunt (and Combat) straight back under the guns next
   * frame. Five tiles minimum (owner order), wound-scaled up to three
   * more - a real retreat, never a step to the next re-engagement.
   */
  private def fleeAway(unit: FriendlyUnitInfo, threatPixel: Pixel, label: String, extraMarginPx: Double = 0.0): Boolean = {
    unit.agent.toAttack = None
    unit.agent.act(label)
    val woundMarginPx = DarkTemplarEvade.woundEscapeMarginTiles(unit.totalHealth, unit.unitClass.maxTotalHealth) * 32.0 + extraMarginPx
    var away = unit.pixel.project(threatPixel, -(5.0 * 32.0 + woundMarginPx))
    // Never flee onto another gun: if the destination lands inside any
    // completed cannon's keep-out ring, recompute it from the CLUSTER
    // centroid - one stable direction out of the whole nest, never a
    // per-cannon bend that flips sign frame to frame as the nearest
    // gun alternates.
    val cannons = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && DTAvoidCannon.isCompletedCannon(e) &&
        unit.pixelDistanceEdge(e) <= 15.0 * 32.0).toSeq
    if (cannons.nonEmpty) {
      val centroid = Pixel(
        cannons.map(_.pixel.x).sum / cannons.size,
        cannons.map(_.pixel.y).sum / cannons.size)
      val clusterRadiusPx = cannons.map(_.pixel.pixelDistance(centroid)).reduceOption(_ max _).getOrElse(0.0)
      val ringPx = DTAvoidCannon.keepOutTiles * 32.0 + clusterRadiusPx +
        cannons.map(DTAvoidCannon.halfExtentPx).max + DTAvoidCannon.halfExtentPx(unit) + woundMarginPx
      if (away.pixelDistance(centroid) < ringPx) {
        val dx = unit.pixel.x - centroid.x
        val dy = unit.pixel.y - centroid.y
        val len = math.max(1.0, math.hypot(dx, dy))
        val (dirX, dirY) =
          if (len > 1.0) (dx / len, dy / len)
          else {
            val ax = away.x - centroid.x
            val ay = away.y - centroid.y
            val alen = math.max(1.0, math.hypot(ax, ay))
            (ax / alen, ay / alen)
          }
        away = Pixel(
          (centroid.x + dirX * ringPx).toInt,
          (centroid.y + dirY * ringPx).toInt)
      }
    }
    val dest = ?(away.walkable, away, away.walkablePixel)
    unit.agent.decision.set(dest)
    Commander.move(unit)

    true
  }

  /**
   * Cannon-protected target (thin game seam over the kernel): some
   * completed enemy Photon Cannon - remembered behind fog of war
   * counts exactly like a seen one - already covers this ground, so
   * walking to the target here ends inside that cannon's reach and
   * the ring/evade loop re-arms on arrival. Struck from the pick:
   * the blade chooses a target it can swing at from safe ground.
   */
  /** Completed remembered cannons (pool seam for the pick filters):
    * prefilter radius covers the triangle - a gun can protect a
    * target 15 tiles from us only within range+15 of us. */
  private def completedCannonsNear(unit: FriendlyUnitInfo): Seq[UnitInfo] =
    With.units.enemy.view.filter(gun =>
      gun.alive && gun.likelyStillThere && DTAvoidCannon.isCompletedCannon(gun) &&
        unit.tileDistanceEdge(gun) <= DarkTemplarEvade.protectedListTiles + 8.0).toSeq

  private def cannonProtected(unit: FriendlyUnitInfo, target: UnitInfo, cannons: Seq[UnitInfo]): Boolean =
    cannons.exists(gun =>
      DarkTemplarEvade.isProtected(
        unit.tileDistanceEdge(target),
        target.tileDistanceEdge(gun),
        gun.pixelRangeAgainst(unit) * Maff.inv32))

  private def coveredByDetector(unit: FriendlyUnitInfo, target: UnitInfo, detectors: Seq[UnitInfo]): Boolean =
    DarkTemplarEvade.underDetection(
      target.pixel,
      detectors.map { d =>
        // Wounded overlord berth rides the same extra the evade
        // latch widens by (review fix): hunt filter and evade
        // band agree, so a claimed target cannot re-arm the
        // widened evade on arrival.
        val extraPx = if (Zerg.Overlord(d))
          DarkTemplarEvade.overlordEvadeExtraTiles(unit.shields(), unit.woundPercentBonus(0.0, 7.0)) * 32.0
        else 0.0
        (d.pixel, d.sightPixels.toDouble + extraPx)
      })

  // Latched arrival termini by unit (reset per game from
  // CherryVis.initialize, the diagnostics reset seam).
  private val arrivedTermini = scala.collection.mutable.HashMap.empty[Int, Pixel]

  def reset(): Unit = arrivedTermini.clear()

  /** Terminus-arrival seam: intent terminus within tolerance,
    * latched per terminus pixel so the chase outward past the
    * tolerance ring does not re-open the dressing walk. The latch
    * releases once the blade is far from that terminus again
    * (terminusLatchReleases), so a re-sent blade to the same base
    * walks in instead of shelling whatever stands near its spawn. */
  private def arrivedAtRaidTerminus(unit: FriendlyUnitInfo): Boolean =
    unit.intent.terminus.exists(terminus => {
      val distTiles = unit.pixelDistanceCenter(terminus) * Maff.inv32
      if (arrivedTermini.get(unit.id).contains(terminus) && terminusLatchReleases(distTiles))
        arrivedTermini.remove(unit.id)
      arrivedTermini.get(unit.id).contains(terminus) ||
        arrivedAtTerminus(distTiles) && {
          arrivedTermini(unit.id) = terminus
          true
        }
    })
}
