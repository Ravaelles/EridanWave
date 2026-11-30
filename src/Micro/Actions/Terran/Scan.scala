package Micro.Actions.Terran

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Scan extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Terran)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.squadIntent.toScan.isDefined
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = {
    unit.squadIntent.toScan.isDefined
  }
  
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.useTechOnPixel(unit, Terran.ScannerSweep, unit.squadIntent.toScan.get)
    // Ensure we don't spam scan in the absence of a new intention
    unit.squadIntent.toScan = None
    UnitControl.claimedIf(! unit.ready)
  }
}
