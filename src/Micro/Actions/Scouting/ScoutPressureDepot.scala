package Micro.Actions.Scouting

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Targeting.{PvTWallIn, TerranWallIn}
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * Scout depot pressure (owner order 2026-12-30): a healthy
 * worker on Scout/Search that meets a Terran wall-in - wall
 * buildings within five tiles of the enemy main choke - stops
 * walking the wall off and attacks the Supply Depot instead,
 * while totalHp holds at thirty-five or more. Below the line
 * the scout keeps scouting (and the Scout HP gate stands hurt
 * workers down further upstream). Visible depots only: blind
 * swings at fogged memories stay scouting.
 */
object ScoutPressureDepot extends Action {

  /** Hull floor for pressuring the depot, in total HP. */
  val minTotalHp: Int = 35

  /** Latched pressure exit, in total HP (owner order
    * 2026-12-31): once pressuring, the scout keeps attacking
    * until its hull falls to the Scout HP gate floor - one
    * marine chip on a 40hp pool no longer ends a working
    * pressure (Iron trace: 55s of pressure, one hit, drove
    * away). */
  val exitMinTotalHp: Int = 15

  /** Pressure kernel (pure numbers for the suite): scout
    * worker, a wall standing at the enemy main, and a depot
    * target to hit; hull at or past the enter floor, or -
    * while latched - strictly past the exit floor. */
  def scoutPressureApplies(isScoutWorker: Boolean, totalHp: Int, wallNearEnemyMain: Boolean, hasDepotTarget: Boolean, latched: Boolean): Boolean =
    isScoutWorker && wallNearEnemyMain && hasDepotTarget &&
      (if (latched) totalHp > exitMinTotalHp else totalHp >= minTotalHp)

  private val pressureLatch = new Latch

  override def allowed(unit: FriendlyUnitInfo): Boolean = {
    val isScoutWorker = unit.agent.isScout && unit.unitClass.isWorker
    val wall = wallNearEnemyMain
    val depot = depotTargets(unit).nonEmpty
    val pressuring = pressureLatch(unit.id,
      fires = scoutPressureApplies(isScoutWorker, unit.totalHp, wall, depot, latched = false),
      releases = ! scoutPressureApplies(isScoutWorker, unit.totalHp, wall, depot, latched = true),
      initial = false)
    unit.canAttack && unit.intent.canFight && pressuring
  }

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    unit.agent.toAttack = Maff.minBy(depotTargets(unit))(unit.pixelDistanceEdge(_))
    Commander.attack(unit)
  }

  /** Wall standing at the enemy main choke (thin seam): the
    * shared PvTWallIn per-choke pieces - one wall definition,
    * not a fourth. */
  private def wallNearEnemyMain: Boolean =
    PvTWallIn.enemyMainPieces.exists(TerranWallIn.isWallPiece)

  /** Visible Supply Depots among the wall pieces (thin seam). */
  private def depotTargets(unit: FriendlyUnitInfo): Seq[UnitInfo] =
    PvTWallIn.enemyMainPieces.view.filter(e => e.visible && Terran.SupplyDepot(e)).toSeq
}
