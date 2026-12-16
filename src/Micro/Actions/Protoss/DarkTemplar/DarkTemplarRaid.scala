package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Maff
import Micro.Actions.{Action, UnitControl}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{NearestShot}
import Micro.Targeting.DarkTemplarTargets
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Dark Templar raid (surrounding preemptor, BeDarkTemplar untouched):
 * the brain owns guns, holds and retreats - the raid's old escape
 * flee from static guns fought the brain's standoff hold for the
 * same band frame after frame (owner order, BetaStar f13749-13848:
 * Stop, Avoid, Evade, Stop... dead), so the gun leg is gone and the
 * brain is the single decider at the cannon edge again. One job
 * remains: an enemy worker inside a tile and a twentieth dies
 * before the base and before holding - unless a prey building
 * already stands in reach, which outranks the worker (owner
 * order). Claiming
 * makes the unit unready, so the brain never re-votes the same frame.
 */
object DarkTemplarRaid extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits

  /** Workers this close always die first, in tiles: better than the base. */
  val workerDefaultTiles: Double = 1.05

  def shouldTakeWorker(distTiles: Double): Boolean =
    distTiles <= workerDefaultTiles

  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.DarkTemplar(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Protoss.DarkTemplar(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    Protoss.DarkTemplar(unit) && unit.canMove && ! unit.loaded

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    if (takeWorkers(unit)) return UnitControl.Claimed

    UnitControl.Declined
  }

  private def takeWorkers(unit: FriendlyUnitInfo): Boolean = {
    // Building in reach outranks the worker (owner order): while a
    // prey building stands inside the blade's reach the brain's
    // building priority owns the swing - the worker waits its turn.
    if (unit.matchups.targets.exists(t =>
      t.alive && t.visible && t.unitClass.isBuilding && DarkTemplarTargets.isPrey(t.unitClass) && unit.inRangeToAttack(t))) return false

    val workers = unit.matchups.targets.view.filter(t =>
      t.alive && t.visible && unit.canAttack(t) && t.unitClass.isWorker &&
        shouldTakeWorker(unit.pixelDistanceEdge(t) * Maff.inv32)).toSeq
    if (workers.isEmpty) return false

    NearestShot.take(unit, "HuntEnemyWorkers", workers)
  }
}
