package Micro.Actions.Scouting

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Targeting.PvTWallIn
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * Scout depot pressure (owner order 2026-12-30): a healthy
 * worker on Scout/Search that meets a Terran wall-in - wall
 * buildings within five tiles of the enemy main choke - stops
 * walking the wall off and attacks the Supply Depot instead,
 * entering at totalHp thirty-five or more and holding while
 * totalHp holds at thirty-four or more (owner order
 * 2027-01-01). Below the line the scout keeps scouting (and
 * the Scout HP gate stands hurt workers down further
 * upstream). Visible depots only: blind
 * swings at fogged memories stay scouting.
 */
object ScoutPressureDepot extends Action {

  /** Hull floor for pressuring the depot, in total HP. */
  val minTotalHp: Int = 35

  /** Latched pressure hold floor, in total HP (owner order
    * 2027-01-01, superseding the 2026-12-31 line): once
    * pressuring, the scout does not stop attacking while
    * totalHp holds at thirty-four or more. There is no time
    * cutoff - the only stand-downs are this hull floor, the
    * wall/depot going away, and eligibility. */
  val exitMinTotalHp: Int = 34

  /** Pressure kernel (pure numbers for the suite): scout
    * worker, a wall standing at the enemy main, and a depot
    * target to hit; hull at or past the enter floor, or -
    * while latched - at or past the hold floor. */
  def scoutPressureApplies(isScoutWorker: Boolean, totalHp: Int, wallNearEnemyMain: Boolean, hasDepotTarget: Boolean, latched: Boolean): Boolean =
    isScoutWorker && wallNearEnemyMain && hasDepotTarget &&
      (if (latched) totalHp >= exitMinTotalHp else totalHp >= minTotalHp)

  private val pressureLatch = new Latch

  override def allowed(unit: FriendlyUnitInfo): Boolean = {
    val isScoutWorker = unit.agent.isScout && unit.unitClass.isWorker
    val eligible = unit.canAttack && unit.intent.canFight
    val wall = wallNearEnemyMain
    val depot = depotTargets(unit).nonEmpty
    // Eligibility conjuncts vote in both latch terms (review
    // fix): an ineligible frame can neither enter nor hold
    // pressure - the latch never fires on a hull that could
    // not act, so HP 34 holds only after a legal enter.
    val pressuring = pressureLatch(unit.id,
      fires = eligible && scoutPressureApplies(isScoutWorker, unit.totalHp, wall, depot, latched = false),
      releases = ! eligible || ! scoutPressureApplies(isScoutWorker, unit.totalHp, wall, depot, latched = true),
      initial = false)
    pressuring
  }

  /** Per-game latch reset (review fix): wired beside the other
    * action resets in CherryVis.initialize. */
  def reset(): Unit = pressureLatch.reset()

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    unit.agent.toAttack = Maff.minBy(depotTargets(unit))(unit.pixelDistanceEdge(_))
    Commander.attack(unit)
  }

  /** Wall standing at the enemy main choke (thin seam): the
    * shared PvTWallIn per-choke pieces - one wall definition,
    * not a fourth. */
  private def wallNearEnemyMain: Boolean = {
    val pieces = PvTWallIn.enemyMainPieces
    PvTWallIn.detected(
      buildingCount = pieces.size,
      depotNear = pieces.exists(Terran.SupplyDepot(_)),
      raxNear = pieces.exists(Terran.Barracks(_)))
  }

  /** Visible Supply Depots among the wall pieces (thin seam). */
  private def depotTargets(unit: FriendlyUnitInfo): Seq[UnitInfo] =
    PvTWallIn.enemyMainPieces.view.filter(e => e.visible && Terran.SupplyDepot(e)).toSeq
}
