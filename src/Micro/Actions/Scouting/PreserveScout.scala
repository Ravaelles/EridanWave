package Micro.Actions.Scouting

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Actions.Combat.Maneuvering.Retreat
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object PreserveScout extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    ! CitadelSweep.held(unit) && (
      (unit.matchups.framesOfSafety <= 24 &&
        unit.matchups.threats.exists( ! _.unitClass.isWorker)) ||
        unit.totalHealth < 6
        // No stop-start: once fleeing, keep fleeing while anything in range
 || // can still hit us, instead of resuming the march between volleys.
        unit.matchups.threatsInRange.exists(t => ! t.unitClass.isWorker && t.canAttack(unit)))
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    ! CitadelSweep.held(unit) && (
      (unit.matchups.framesOfSafety <= 24
        && unit.matchups.threats.exists( ! _.unitClass.isWorker))
        || unit.totalHealth < 6
        // No stop-start: once fleeing, keep fleeing while anything in range
        // can still hit us, instead of resuming the march between volleys.
        || unit.matchups.threatsInRange.exists(t => ! t.unitClass.isWorker && t.canAttack(unit))))
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    // FindBuildings can usually safely path around threats
    SearchWhenBored.delegate(unit)
    Retreat.delegate(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
