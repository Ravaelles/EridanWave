package Micro.Actions.Protoss

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Action
import Micro.Agency.{Commander, UnitBehavior}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets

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
   * Worker-swing cooldown line (owner order): at or below this many
   * frames of weapon cooldown, a worker in weapon range is the
   * DT's overriding target - ahead of mines, statics and every
   * other pick, with no detector or cannon-distance gate: the
   * swing is ready now, take the worker kill.
   */
  val workerSwingCooldown: Int = 5

  def workerSwingReady(cooldownLeft: Int): Boolean =
    cooldownLeft <= workerSwingCooldown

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
    // Worker priority first (owner order): weakest worker already in
    // weapon reach while the swing is nearly ready. Claiming here
    // also holds the mine snipe and cannon-safe legs below off this
    // frame (both check agent.toAttack).
    if (workerSwingReady(unit.cooldownLeft)) {
      pickTarget(unit, unit.matchups.targetsInRange.view.filter(t =>
        t.isWorker && AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t)).toSeq)
        .foreach(target => {
          unit.agent.toAttack = Some(target)
          unit.agent.act(this)
          Commander.attack(unit)
        })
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
        if (snipe) {
          unit.agent.toAttack = Some(mine)
          unit.agent.act(this)
          Commander.attack(unit)
        }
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
          AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t)
            && ! t.unitClass.isBuilding && mayEngagePastStatic(nearestStaticTilesTo(t))).toSeq)
          .foreach(target => {
            unit.agent.toAttack = Some(target)
            unit.agent.act(this)
            Commander.attack(unit)
          })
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
    // under-construction shells are not the base).
    if (unit.agent.toAttack.isEmpty && arrivedAtRaidTerminus(unit)) {
      Maff.minBy(unit.matchups.enemies.view.filter(t =>
        t.alive && t.complete && t.unitClass.isBuilding && AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t)))(t => unit.pixelDistanceEdge(t))
        .foreach(target => {
          unit.agent.toAttack = Some(target)
          unit.agent.act(this)
          Commander.attack(unit)
        })
    }
  }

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
