package Micro.Actions.Basic

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.{BuildIntent, Commander}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Addon extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.unitClass.isBuilding
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Terran)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    addonIntent(unit).isDefined
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  def addonIntent(unit: FriendlyUnitInfo): Option[BuildIntent] = unit.squadIntent.toBuild.find(b => b.unitClass.isAddon && b.startNow)
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = addonIntent(unit).isDefined
  
  override def perform(unit: FriendlyUnitInfo): UnitControl =
    addonIntent(unit) match {
      case Some(b) => Commander.addon(unit, b.unitClass); UnitControl.Claimed
      case None    => UnitControl.Declined
    }
}
