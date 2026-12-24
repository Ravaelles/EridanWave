package Micro.Actions.Basic

import Information.Geography.Types.Base
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import scala.collection.mutable

/**
 * Pure worker-support rule with one game-aware seam: a miner joins a fight
 * only while a friendly warrior is actually fighting nearby. When the army
 * disengages no warrior is left fighting, so the miner withdraws too
 * instead of trading alone after the cluster has gone home. Joining
 * additionally needs the fight to already sit on our warriors (any race -
 * zealot, marine or zergling anchors; miners help the frontline, never
 * duel alone past it) and the miner to hold at or behind the alpha
 * centroid's distance from home (never further out).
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

  /** Enemies this close to any of our warriors mean a fight worth joining, in tiles. */
  val warriorAnchorTiles: Double = 3.0

  /** Anchor-warrior read (pure flags for the suite): any race's fighting
    * class anchors - the seam must never hard-code one race's melee unit,
    * or other races' workers are permanently unsupported. */
  def isAnchorWarrior(isWarrior: Boolean, isWorker: Boolean): Boolean =
    isWarrior && ! isWorker

  def mayFight(fightingWarriorsNearby: Int, totalHealth: Int): Boolean =
    fightingWarriorsNearby > 0 && totalHealth > fightHp

  /** An enemy this close to any of our warriors (pure tiles for the suite):
    * the frontline already holds the fight, so the miner may join it. Anything
    * further out is a solo duel the miner must not start. */
  def anchoredFight(enemyGapTiles: Double): Boolean =
    enemyGapTiles <= warriorAnchorTiles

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

  // Army-wide anchors are identical for every worker in a frame: memoize
  // per frame (PvZFightGate/BaseHug pattern) instead of rescanning per
  // worker call - supported() runs for every miner in Gather/Fight.
  private var memoFrame: Int = Int.MinValue
  private var memoNearestEnemyTiles: Double = Double.PositiveInfinity
  private val memoFarthestByBase = mutable.HashMap.empty[Base, Double]

  /** Per-game memo reset (frame numbers restart every game). */
  def resetMemo(): Unit = {
    memoFrame = Int.MinValue
    memoNearestEnemyTiles = Double.PositiveInfinity
    memoFarthestByBase.clear()
  }

  private def rollMemo(): Unit = {
    if (memoFrame != With.frame) {
      memoFrame = With.frame
      memoNearestEnemyTiles = computeNearestEnemyToWarriors()
      memoFarthestByBase.clear()
    }
  }

  /** Nearest live ground enemy to any of our warriors, in tiles (memoized per frame).
    * Deliberately army-global (review disposition): supported()
    * conjuncts mayFight (a fighting warrior beside THIS worker),
    * holdsLine and pastFarthestWarrior localize the worker, so this
    * gate only answers "is anyone fighting near a warrior at all" -
    * a worker with no enemy in its own matchups has nothing to hit
    * regardless. Per-worker anchoring was considered and refused:
    * it would reintroduce the per-worker army scan the memo removed. */
  private def nearestEnemyToWarriors(): Double = {
    rollMemo()
    memoNearestEnemyTiles
  }

  private def computeNearestEnemyToWarriors(): Double = {
    val warriors = With.units.ours.view.filter(u => u.alive && isAnchorWarrior(u.unitClass.isWarrior, u.unitClass.isWorker)).toSeq
    if (warriors.isEmpty) return Double.PositiveInfinity

    With.units.enemy.view.filter(e => e.alive && ! e.unitClass.isFlyer).flatMap(e =>
      warriors.map(w => e.pixelDistanceCenter(w.pixel) * Maff.inv32)).reduceOption(_ min _)
      .getOrElse(Double.PositiveInfinity)
  }

  /** Farthest warrior's ground tiles from a base (memoized per frame per base). */
  private def farthestWarriorTiles(base: Base): Double = {
    rollMemo()
    memoFarthestByBase.getOrElseUpdate(base,
      With.units.ours.view
        .filter(o => o.alive && isAnchorWarrior(o.unitClass.isWarrior, o.unitClass.isWorker))
        .map(_.tile.groundTiles(base.heart).toDouble).reduceOption(_ max _)
        .getOrElse(Double.NegativeInfinity))
  }

  /** Ground tiles from home: the miner's, then the alpha centroid's. */
  private def groundTilesFromHome(p: Pixel): Double =
    if (With.geography.ourBases.isEmpty) Double.PositiveInfinity
    else With.paths.groundTilesManhattan(p.tile, With.geography.ourMain.heart.center.tile).toDouble

  def supported(worker: FriendlyUnitInfo): Boolean = mayFight(
    worker.matchups.allies.count(_.friendly.exists(ally =>
      isAnchorWarrior(ally.unitClass.isWarrior, ally.unitClass.isWorker)
      && ally.agent.shouldFight
      && ally.pixelDistanceEdge(worker) <= supportPixels)),
    worker.totalHealth) &&
    anchoredFight(nearestEnemyToWarriors()) &&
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
    val combatBaseTiles = farthestWarriorTiles(base)
    if (combatBaseTiles == Double.NegativeInfinity) return false

    pastLine(workerBaseTiles, combatBaseTiles)
  }
}
