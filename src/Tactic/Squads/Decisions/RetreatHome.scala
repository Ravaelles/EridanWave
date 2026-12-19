package Tactic.Squads.Decisions

import Information.Battles.ArmyStrength
import Lifecycle.{PerGame, With}
import Mathematics.Maff
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import scala.collection.mutable

/**
 * Retreat-continuation reads (owner order, BetaStar flap): the local
 * edge and the road home a held retreat measures before letting go.
 * Pure kernels decide, thin seams read - callers vote and walk.
 * Memoized per unit per frame: the march tick and the technique tick
 * read the same vintage instead of re-deriving across a matchup refresh
 * mid-frame (rule 11 - one number for both voters).
 */
object RetreatHome extends PerGame {

  /**
   * Local fight window, in tiles: the same twelve every local bar
   * reads, so the continuation never disagrees with the static-combat
   * verdicts about whose fight this is.
   */
  val localTiles: Double = MarchDress.pushLocalTiles

  /**
   * Baseless map (situation read, conventions rule 31): no bases
   * exist - UMS fallback geography, or a ladder game whose bases
   * are all gone. Two readers: the retreat limiter (fallbacks
   * there need the army-share floor - nowhere to rout to) and
   * macroGame gates (cohesion drift, DT force) read its negation.
   * Never a map-type flag where the situation is readable.
   */
  def baselessMap: Boolean = With.geography.ourBases.isEmpty

  private var memoFrame: Int = Int.MinValue
  private val memoLocal = new mutable.HashMap[Int, Double]()
  private val memoDist = new mutable.HashMap[Int, Double]()
  private val memoVisible = new mutable.HashMap[Int, Double]()

  private def memoized(unit: FriendlyUnitInfo): (Double, Double) = {
    if (With.frame != memoFrame) {
      memoFrame = With.frame
      memoLocal.clear()
      memoDist.clear()
      memoVisible.clear()
    }
    val id = unit.id
    (memoLocal.getOrElseUpdate(id, computeLocal(unit)),
      memoDist.getOrElseUpdate(id, computeDist(unit)))
  }

  private def memoizedVisible(unit: FriendlyUnitInfo): Double = {
    // Same vintage as the other two reads: one frame memo, cleared
    // with them, so both verdict arms and the technique read the
    // same visible-contact number for a hull in a frame.
    memoized(unit)
    memoVisible.getOrElseUpdate(unit.id, computeVisible(unit))
  }

  /**
   * Relative local strength (owner order, unit.combatEval): 1.0 at
   * parity, 1.5 at +50%. The hull plus its nearby army (warriors,
   * self included) weighed against nearby enemies (warriors plus
   * shooting statics) inside twelve tiles - the fight this hull stands
   * in, never the reinforcements' or the other flank's. Memoized per
   * hull per frame, so every local bar, filter and vote reads one
   * number.
   */
  def combatEval(unit: FriendlyUnitInfo): Double =
    memoized(unit)._1

  /** Pure ratio form of combatEval (1.0 parity, 1.5 +50%), for suites
    * and callers holding strength rows instead of a hull. */
  def combatEval(ours: Double, foe: Double): Double =
    ArmyStrength.score(ours, foe) / 100.0

  private def computeLocal(unit: FriendlyUnitInfo): Double = {
    val localUs = unit.matchups.alliesInclSelf.view.filter(o =>
      o.alive && o.unitClass.isWarrior &&
        unit.pixelDistanceEdge(o) <= localTiles * 32.0).map(_.subjectiveValue).sum
    val localFoe = unit.matchups.enemies.view.filter(e =>
      e.alive && (e.unitClass.isWarrior || e.unitClass.isStaticDefense) &&
        unit.pixelDistanceEdge(e) <= localTiles * 32.0).map(_.subjectiveValue).sum
    combatEval(localUs, localFoe)
  }

  /**
   * Ground road home, in tiles: the unit's own travel to the main
   * heart. No main to measure reads as infinitely far - a baseless
   * map never releases a retreat on arrival it cannot reach.
   */
  def distMainTiles(unit: FriendlyUnitInfo): Double =
    memoized(unit)._2

  /**
   * Nearest VISIBLE enemy, in edge tiles (owner order): live eyes
   * only - fog memories never count, so a remembered foe cannot
   * sustain a retreat the eyes left behind. Non-buildings only:
   * masonry keeps its own game, as every other contact read here.
   * Memoized per hull per frame beside the reads above.
   */
  def nearestVisibleEnemyTiles(unit: FriendlyUnitInfo): Double =
    memoizedVisible(unit)

  /** Visible contact (owner order): a live enemy inside the bar. */
  def visibleContact(unit: FriendlyUnitInfo): Boolean =
    RetreatVerdict.visibleContact(nearestVisibleEnemyTiles(unit))

  private def computeVisible(unit: FriendlyUnitInfo): Double =
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.visible && ! e.unitClass.isBuilding))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

  /** Dragoon-mass bar (owner order, BetaStar): a dragoon fights
    * only with a quarter more dragoons than the enemy has -
    * below that the enemy mass is dangerous and the hull takes
    * the ordinary retreat instead of trading into it. */
  val dragoonMassBar: Double = 1.25

  /** Dragoon-mass retreat (pure counts for the suite): ours below
    * the bar against a live enemy dragoon count. */
  def dragoonMassRetreat(oursDragoons: Int, enemyDragoons: Int): Boolean =
    enemyDragoons > 0 && oursDragoons.toDouble < enemyDragoons * dragoonMassBar

  /** Worker-return radius, in ground tiles from the main (owner
    * order, Steamhammer scatter): a miner further out than this
    * on a one-base game never flees through the planner - it
    * simply walks home and mines again. */
  val workerReturnTiles: Double = 8.0

  /** Worker return (pure flags for the suite): a worker on a
    * one-base game past eight ground tiles from the main. */
  def workerReturnsHome(isWorker: Boolean, ourBases: Int, distMainTiles: Double): Boolean =
    isWorker && ourBases == 1 && distMainTiles > workerReturnTiles

  private def computeDist(unit: FriendlyUnitInfo): Double =
    Information.Geography.Bases.main
      .map(m => unit.tile.groundTiles(m.heart).toDouble)
      .getOrElse(Double.PositiveInfinity)

  /**
   * Retreat continuation (pure flags over the seams above, owner order,
   * BetaStar flap): far from home and locally outgunned the hull keeps
   * walking home instead of turning on a recovered global - the turn
   * re-contacts and re-arms the retreat every few frames. Release owns
   * two doors: a real local edge re-engages, arrival defends.
   */
  def continuationHolds(unit: FriendlyUnitInfo): Boolean =
    RetreatRelease.continuesRetreat(combatEval(unit), distMainTiles(unit))

  override def reset(): Unit = {
    memoFrame = Int.MinValue
    memoLocal.clear()
    memoDist.clear()
    memoVisible.clear()
  }
}
