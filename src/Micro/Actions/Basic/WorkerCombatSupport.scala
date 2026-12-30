package Micro.Actions.Basic

import Information.Geography.Types.Base
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import ProxyBwapi.Races.Protoss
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
   * sending replacements while the fight lasts. Raised 20 -> 24
   * (owner order 2026-12-29): workers fight only at totalHp >= 25 -
   * below the floor, in battle with threats present, they retreat
   * outright (workerRetreatApplies) instead of lingering in the
   * gather-and-potshot limbo (GAME_D9280E88 f4258-4262).
   */
  val fightHp: Int = 24

  /** Enemies this close to any of our warriors mean a fight worth joining, in tiles. */
  val warriorAnchorTiles: Double = 3.0

  /** Anchor-warrior read (pure flags for the suite): any race's fighting
    * class anchors - the seam must never hard-code one race's melee unit,
    * or other races' workers are permanently unsupported. */
  def isAnchorWarrior(isWarrior: Boolean, isWorker: Boolean): Boolean =
    isWarrior && ! isWorker

  def mayFight(fightingWarriorsNearby: Int, totalHealth: Int): Boolean =
    fightingWarriorsNearby > 0 && totalHealth > fightHp

  /** Worker-swarm kernel (pure numbers for the suite, owner
    * order 2026-12-30): healthy workers at better than two to
    * one over enemy combat units swarm instead of yielding -
    * token ling presence at a mineral line with the army away
    * must not march twenty workers home unswung. */
  def swarmApplies(workerCount: Int, enemyCombatCount: Int, totalHealth: Int): Boolean =
    totalHealth > fightHp && workerCount * 2 > enemyCombatCount

  /** Dragoon-overmatch line (owner order 2026-12-30): three or
    * more enemy Dragoons bar worker fights beyond this many
    * ground tiles from the nearest of our bases - range six
    * fire trades probes for nothing past the home ground. */
  val dragoonOvermatchMinDragoons: Int = 3
  val dragoonOvermatchBaseTiles: Double = 10.0

  /** Dragoon-overmatch kernel (pure numbers for the suite). */
  def dragoonOvermatchApplies(enemyDragoons: Int, workerToBaseTiles: Double): Boolean =
    enemyDragoons >= dragoonOvermatchMinDragoons && workerToBaseTiles > dragoonOvermatchBaseTiles

  /** Dragoon-overmatch seam: battle-local enemy Dragoon count
    * against this worker's ground distance to our nearest base.
    * Workers only. */
  def dragoonOvermatch(worker: FriendlyUnitInfo): Boolean = {
    if ( ! worker.unitClass.isWorker) return false

    val enemyDragoons = worker.battle.map(battle =>
      battle.enemy.units.count(u => u.alive && Protoss.Dragoon(u))).getOrElse(0)
    if (enemyDragoons < dragoonOvermatchMinDragoons) return false

    val workerToBaseTiles = With.geography.ourBases.view
      .map(b => worker.tile.groundTiles(b.heart).toDouble)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    dragoonOvermatchApplies(enemyDragoons, workerToBaseTiles)
  }

  /** Worker-swarm seam: battle-local counts (our workers vs
    * enemy combat units in this hull's battle). Workers only -
    * warriors keep their own verdicts. Swarm never overrides
    * the dragoon-overmatch bar above. */
  def swarm(worker: FriendlyUnitInfo): Boolean = {
    if ( ! worker.unitClass.isWorker) return false

    if (dragoonOvermatch(worker)) return false

    worker.battle.exists(battle => swarmApplies(
      workerCount = battle.us.units.count(u => u.alive && u.unitClass.isWorker),
      enemyCombatCount = battle.enemy.units.count(u => u.alive && u.unitClass.isWarrior && ! u.unitClass.isWorker),
      totalHealth = worker.totalHealth))
  }

  /** Hurt-worker retreat kernel (pure flags for the suite, owner
    * order 2026-12-29): below the fight floor, in a battle, with
    * something that can hurt it present - retreat. Binary miner
    * posture: fight at/above the floor (supported), mine while
    * no battle/threats press, retreat when hurt under attack. */
  def workerRetreatApplies(totalHealth: Int, inBattle: Boolean, hasThreats: Boolean): Boolean =
    totalHealth <= fightHp && inBattle && hasThreats

  // Hurt-retreat latch (review fix 2026-12-29): entering is the
  // kernel above; release is threats-gone. Without it, a miner
  // retreating out of battle membership oscillates
  // gather<->retreat frame to frame at the range edge - the
  // latch holds the retreat until the area is actually clear.
  private val hurtLatch = new Utilities.Latch

  def hurtRetreating(worker: FriendlyUnitInfo): Boolean =
    hurtLatch(
      worker.id,
      fires = workerRetreatApplies(worker.totalHealth, worker.battle.isDefined, worker.matchups.threats.nonEmpty),
      releases = worker.matchups.threats.isEmpty)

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

  /** Cannon leash radius, in tiles (owner order 2026-12-28,
    * Steamhammer trace: second base lost, main held with two
    * Photon Cannons, but workers chased fights far outside cannon
    * range and fed the game away): a miner whose base fields a
    * completed Photon Cannon does not fight beyond this distance
    * from the nearest such cannon. */
  val cannonLeashTiles: Double = 4.0

  /** Local combat-eval floor for leash-breaking (owner order
    * 2026-12-28): a locally winning fight (+30% combat eval) may
    * pull the miner off the leash. combatEval reads 1.0 at parity
    * (UnitInfo.combatEval). */
  val cannonLeashCombatEvalMin: Double = 1.3

  /** Shield floor for leash-breaking (owner order 2026-12-28):
    * the miner must also still hold at least this many shield
    * points - a stripped hull stays under its cannons. */
  val cannonLeashMinShields: Int = 5

  /** Cannon-leash kernel (pure numbers for the suite): binds when
    * the worker's base fields a cannon, the worker is past the
    * leash radius from the nearest one, and neither exception
    * term (winning local eval AND shields intact) holds.
    * Scope (review note 2026-12-29): supported() is not the single
    * fight gate - Fight's worker-retreat leg also yields to the
    * older rich-army/crush no-retreat orders, so at a rich bank a
    * miner fights past the leash; that precedence is intended by
    * the 2026-12-25 rich order and restated here so the leash
    * commit does not overclaim. Protoss cannons only - no
    * turret/spore leash exists for Terran/Zerg workers. */
  def cannonLeashApplies(hasCannonAtBase: Boolean, workerToNearestCannonTiles: Double, combatEval: Double, shields: Int): Boolean =
    hasCannonAtBase && workerToNearestCannonTiles > cannonLeashTiles &&
      ! (combatEval >= cannonLeashCombatEvalMin && shields >= cannonLeashMinShields)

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

  // Swarm overrides the anchor/line/leash gates (owner order
  // 2026-12-30): overwhelming worker numbers ARE the support -
  // the warrior-anchor chain below still owns every other case.
  // The dragoon-overmatch bar sits above BOTH paths: three-plus
  // enemy Dragoons bar worker fights past ten tiles from base
  // however the fight was sanctioned (Gather/Potshot flicker
  // trace f20120).
  def supported(worker: FriendlyUnitInfo): Boolean = ! dragoonOvermatch(worker) && (swarm(worker) || mayFight(
    worker.matchups.allies.count(_.friendly.exists(ally =>
      isAnchorWarrior(ally.unitClass.isWarrior, ally.unitClass.isWorker)
      && ally.agent.shouldFight
      && ally.pixelDistanceEdge(worker) <= supportPixels)),
    worker.totalHealth) &&
    anchoredFight(nearestEnemyToWarriors()) &&
    holdsLine(
      groundTilesFromHome(worker.pixel),
      groundTilesFromHome(With.tactics.attackSquad.centroidGround)) &&
    ! pastFarthestWarrior(worker) &&
    ! cannonLeashBinds(worker))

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

  /**
   * Cannon leash seam (thin game read over the pure kernel,
   * owner order 2026-12-28): the worker's nearest base fields a
   * completed Photon Cannon, and the worker sits past the leash
   * radius from the nearest such cannon - it does not fight
   * (miners keep mining under their guns) unless its local fight
   * is winning by the eval/shield exception. Baseless maps and
   * cannon-less bases never bind.
   */
  private def cannonLeashBinds(worker: FriendlyUnitInfo): Boolean = {
    val base = Maff.minBy(With.geography.ourBases)(b =>
      worker.tile.groundTiles(b.heart)).getOrElse(return false)

    val cannons = With.units.ours.view
      .filter(u => u.alive && u.complete && Protoss.PhotonCannon(u) && u.base.contains(base))
    val nearestCannonTiles = cannons
      .map(c => worker.pixelDistanceCenter(c.pixel) * Maff.inv32).reduceOption(_ min _)
      .getOrElse(return false)

    cannonLeashApplies(
      hasCannonAtBase = true,
      workerToNearestCannonTiles = nearestCannonTiles,
      combatEval = worker.combatEval(),
      shields = worker.shields())
  }
}
