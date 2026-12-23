package Micro.Actions.Basic

import Lifecycle.With
import Mathematics.Maff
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
 * (Ported from f/step-a; Steamhammer scatter fix.)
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

  /**
   * Past the farthest warrior (pure tiles for the suite, owner
   * order, Steamhammer scatter): the miner stands further out
   * from our base than the farthest combat unit we have - it is
   * the vanguard, not the support, so it yields instead of
   * trading alone. The reference is the MAXIMUM warrior distance
   * to the base, never a windowed minimum: windowed reads went
   * infinite once the army marched past the window, and miners
   * ran twenty tiles past a five-tile line.
   */
  def pastLine(workerBaseTiles: Double, combatBaseTiles: Double): Boolean =
    workerBaseTiles > combatBaseTiles

  /** Nearest live ground enemy to any of our Zealots, in tiles. */
  private def nearestEnemyToZealots(): Double = {
    val zealots = With.units.ours.view.filter(u => u.alive && Protoss.Zealot(u)).toSeq
    if (zealots.isEmpty) return Double.PositiveInfinity

    With.units.enemy.view.filter(e => e.alive && ! e.unitClass.isFlyer).flatMap(e =>
      zealots.map(z => e.pixelDistanceCenter(z.pixel) * Maff.inv32)).reduceOption(_ min _)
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
      groundTilesFromHome(With.tactics.attackSquad.centroidGround)) &&
    ! pastFarthestWarrior(worker)

  /**
   * Past the farthest warrior (thin game seam over the pure kernel
   * above, owner order): a miner further out from its nearest base
   * than our farthest combat unit from that base is the vanguard -
   * it yields instead of trading alone. We fight together or not
   * at all: the line is the farthest warrior, anywhere on the map,
   * never a windowed minimum that goes infinite once the army
   * marched past it. No warriors at all reads as no support (the
   * mayFight gate above already failed); miners keep mining.
   */
  private def pastFarthestWarrior(worker: FriendlyUnitInfo): Boolean = {
    val base = Maff.minBy(With.geography.ourBases)(b =>
      worker.tile.groundTiles(b.heart)).getOrElse(return false)
    val workerBaseTiles = worker.tile.groundTiles(base.heart).toDouble
    val combatBaseTiles = With.units.ours.view.filter(o =>
      o.alive && o.unitClass.isWarrior)
      .map(_.tile.groundTiles(base.heart).toDouble).reduceOption(_ max _)
      .getOrElse(return false)
    pastLine(workerBaseTiles, combatBaseTiles)
  }
}
