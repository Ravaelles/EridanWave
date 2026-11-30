package Micro.Actions.Terran

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object FinishConstruction extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Terran)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.squadIntent.toFinish.isDefined
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = {
    unit.squadIntent.toFinish.isDefined
  }

  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.rightClick(unit, unit.squadIntent.toFinish.get)
    UnitControl.claimedIf(! unit.ready)
  }
}
