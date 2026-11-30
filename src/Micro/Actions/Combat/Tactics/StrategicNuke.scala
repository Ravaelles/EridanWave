package Micro.Actions.Combat.Tactics

import Micro.Actions.UnitControl
import Lifecycle.With
import Micro.Actions.Action
import Micro.Agency.Commander
import Utilities.UnitFilters.{IsAll, IsComplete}
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object StrategicNuke extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Terran)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.agent.toNuke.isDefined
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  override def allowed(unit: FriendlyUnitInfo): Boolean = unit.agent.toNuke.isDefined
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    val target = unit.agent.toNuke.get
    unit.agent.decision.set(target)
    
    lazy val haveANuke = With.units.existsOurs(IsAll(Terran.NuclearMissile, IsComplete))
    if (unit.tileDistanceCenter(target) < 11.0 && haveANuke) {
      Commander.useTechOnPixel(unit, Terran.NuclearStrike, target)
    }
    UnitControl.claimedIf(! unit.ready)
  }
}
