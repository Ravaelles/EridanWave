package Micro.Actions.Basic

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Unstick extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove && ! unit.flying && ! unit.loaded && ! unit.unitClass.floats && ! Protoss.Reaver(unit) && unit.canAttack
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canMove &&
      ! unit.flying &&
      ! unit.loaded &&
      ! unit.unitClass.floats &&
      ! Protoss.Reaver(unit) &&
      unit.canAttack &&
      unit.seeminglyStuck
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.canMove
    && ! unit.flying
    && ! unit.loaded
    && ! unit.unitClass.floats
    && ! Protoss.Reaver(unit)
    && unit.canAttack
    && unit.seeminglyStuck
  )
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.stop(unit)
    UnitControl.Claimed
  }
}
