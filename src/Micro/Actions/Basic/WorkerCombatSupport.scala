package Micro.Actions.Basic

import Lifecycle.With
import Mathematics.Points.Pixel
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Pure worker-support rule with one game-aware seam: a miner joins a fight
 * only while a friendly warrior is actually fighting nearby. When the army
 * disengages no warrior is left fighting, so the miner withdraws too
 * instead of trading alone after the cluster has gone home. Joining
 * additionally needs the fight to already sit on our Zealots (miners
 * help blades, never duel alone past them) and the miner to hold at or
 * behind the alpha centroid's distance from home (never further out).
 */
object WorkerCombatSupport {

  /** Warriors within this many tiles anchor the miner, in tiles. */
  val supportTiles: Int = 10

  val supportPixels: Double = 32.0 * supportTiles

  /**
   * Fighting hulls retire at or below this many hit points: a dying
   * worker trades the mineral line for nothing, and the staffing keeps
   * sending replacements while the fight lasts.
   */
  val fightHp: Int = 20

  /** Enemies this close to any of our Zealots mean a fight worth joining, in tiles. */
  val zealotAnchorTiles: Double = 3.0

  def mayFight(fightingWarriorsNearby: Int, totalHealth: Int): Boolean =
    fightingWarriorsNearby > 0 && totalHealth > fightHp

  /** An enemy this close to any of our Zealots (pure tiles for the suite):
    * the blades already hold the fight, so the miner may join it. Anything
    * further out is a solo duel the miner must not start. */
  def anchoredFight(enemyGapTiles: Double): Boolean =
    enemyGapTiles <= zealotAnchorTiles

  /** Not past the pack (pure tiles for the suite): the miner must stay at
    * or behind the alpha centroid's ground distance from home - walking
    * further out starts a duel past the army instead of helping it. */
  def holdsLine(myTiles: Double, packTiles: Double): Boolean =
    myTiles <= packTiles

  /** Nearest live ground enemy to any of our Zealots, in tiles. */
  private def nearestEnemyToZealots(): Double = {
    val zealots = With.units.ours.view.filter(u => u.alive && Protoss.Zealot(u)).toSeq
    if (zealots.isEmpty) return Double.PositiveInfinity

    With.units.enemy.view.filter(e => e.alive && ! e.unitClass.isFlyer).flatMap(e =>
      zealots.map(z => e.pixelDistanceCenter(z.pixel) * Mathematics.Maff.inv32)).reduceOption(_ min _)
      .getOrElse(Double.PositiveInfinity)
  }

  /** Ground tiles from home: the miner's, then the alpha centroid's. */
  private def groundTilesFromHome(p: Pixel): Double =
    if (With.geography.ourBases.isEmpty) Double.PositiveInfinity
    else With.paths.groundTilesManhattan(p.tile, With.geography.ourMain.heart.center.tile).toDouble

  def supported(worker: FriendlyUnitInfo): Boolean = mayFight(
    worker.matchups.allies.count(_.friendly.exists(ally =>
      ally.unitClass.isWarrior
      && ! ally.unitClass.isWorker
      && ally.agent.shouldFight
      && ally.pixelDistanceEdge(worker) <= supportPixels)),
    worker.totalHealth) &&
    anchoredFight(nearestEnemyToZealots()) &&
    holdsLine(
      groundTilesFromHome(worker.pixel),
      groundTilesFromHome(With.tactics.attackSquad.centroidGround))
}
