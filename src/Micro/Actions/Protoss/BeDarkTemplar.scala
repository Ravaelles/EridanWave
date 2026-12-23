package Micro.Actions.Protoss

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.{Commander, UnitBehavior}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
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

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.DarkTemplar(unit)

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    // Worker priority first (owner order): weakest worker already in
    // weapon reach while the swing is nearly ready. Claiming here
    // also holds the mine snipe and cannon-safe legs below off this
    // frame (both check agent.toAttack).
    if (workerSwingReady(unit.cooldownLeft)) {
      Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
        t.isWorker && AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t)))(_.totalHealth)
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
        Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
          AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t)
            && ! t.unitClass.isBuilding && mayEngagePastStatic(nearestStaticTilesTo(t))))(_.totalHealth)
          .foreach(target => {
            unit.agent.toAttack = Some(target)
            unit.agent.act(this)
            Commander.attack(unit)
          })
      }
    }
  }
}
