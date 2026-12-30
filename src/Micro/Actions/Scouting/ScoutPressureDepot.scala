package Micro.Actions.Scouting

import Information.Geography.Chokes
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Targeting.TerranWallIn
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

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

  /** Wall buildings this close to the enemy main choke count
    * as the wall-in, in tiles. */
  val wallRadiusTiles: Double = 5.0

  /** Pressure kernel (pure numbers for the suite): scout
    * worker, hull at or past the floor, a wall standing at the
    * enemy main, and a depot target to hit. */
  def scoutPressureApplies(isScoutWorker: Boolean, totalHp: Int, wallNearEnemyMain: Boolean, hasDepotTarget: Boolean): Boolean =
    isScoutWorker && totalHp >= minTotalHp && wallNearEnemyMain && hasDepotTarget

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.intent.canFight &&
      scoutPressureApplies(
        isScoutWorker = unit.agent.isScout && unit.unitClass.isWorker,
        totalHp = unit.totalHp,
        wallNearEnemyMain = wallNearEnemyMain,
        hasDepotTarget = depotTargets(unit).nonEmpty)

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    unit.agent.toAttack = Maff.minBy(depotTargets(unit))(unit.pixelDistanceEdge(_))
    Commander.attack(unit)
  }

  /** Wall standing at the enemy main choke (thin seam):
    * remembered Terran wall pieces inside the radius. */
  private def wallNearEnemyMain: Boolean =
    Chokes.enemyMainChoke.exists(choke =>
      With.units.enemy.exists(e =>
        e.alive && e.likelyStillThere && TerranWallIn.isWallPiece(e) &&
          TerranWallIn.distToChokeTiles(e.pixel, choke) <= wallRadiusTiles))

  /** Visible Supply Depots inside the wall radius (thin seam). */
  private def depotTargets(unit: FriendlyUnitInfo): Seq[UnitInfo] =
    Chokes.enemyMainChoke.toSeq.flatMap(choke =>
      With.units.enemy.view.filter(e =>
        e.alive && e.visible && Terran.SupplyDepot(e) &&
          TerranWallIn.distToChokeTiles(e.pixel, choke) <= wallRadiusTiles).toSeq)
}
