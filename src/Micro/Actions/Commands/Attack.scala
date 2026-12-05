package Micro.Actions.Commands

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Attack extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canAttack
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && ! KiteAwayBehavior.wantsKite(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && ! KiteAwayBehavior.wantsKite(unit)
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.attack(unit)

    UnitControl.claimedIf(! unit.ready)
  }
}
