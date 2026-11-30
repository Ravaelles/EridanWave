package Micro.Actions.Protoss.Carrier

import Micro.Actions.UnitControl
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Orders
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

object WarmUpInterceptors extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Carrier(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = (
    unit.interceptors.exists(i => i.complete && i.order == Orders.Nothing)
    && unit.matchups.targets.isEmpty
    && unit.pixelDistanceCenter(unit.agent.destinationFinal()) < 32.0 * 5.0)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.interceptors.exists(i => i.complete && i.order == Orders.Nothing)
    && unit.matchups.targets.isEmpty
    && unit.pixelDistanceCenter(unit.agent.destinationFinal()) < 32.0 * 5.0)

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    def isLegal(target: UnitInfo): Boolean = (
      unit.canAttack(target)
      && target.totalHealth > Protoss.Zealot.maxTotalHealth - 10
      && ! target.is(Protoss.Carrier))

    unit.agent.toAttack =
      Maff.maxBy(unit.zone.units.filter(u => isLegal(u) && unit.inRangeToAttack(u)))(_.totalHealth)
      .orElse(Maff.minBy(unit.zone.units.filter(u => isLegal(u)))(_.pixelDistanceCenter(unit)))
    Commander.attack(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
