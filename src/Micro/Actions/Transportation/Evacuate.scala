package Micro.Actions.Transportation

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Evacuate extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.isTransport
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.isTransport && unit.loadedUnits.nonEmpty && unit.matchups.framesToLive < unit.loadedUnits.size * 24
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.isTransport && unit.loadedUnits.nonEmpty && unit.matchups.framesToLive < unit.loadedUnits.size * 24
  )
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    unit.loadedUnits.headOption.foreach(Commander.unload(unit, _))
    Retreat.delegate(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
