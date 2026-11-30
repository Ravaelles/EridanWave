package Micro.Actions.Scouting.Harass

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object KnockKnock extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canAttack
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.agent.isScout &&
      unit.squadIntent.canFight &&
      (unit.zone != unit.agent.destinationFinal().zone || unit.agent.destinationFinal().zone.edges.exists(_.contains(unit.pixel))) &&
      unit.matchups.threats.size == 1 &&
      unit.matchups.threats.forall(threat =>
        unit.canAttack(threat) &&
        threat.unitClass.isWorker &&
        unit.agent.destinationFinal().zone.edges.exists(_.contains(threat.pixel)) &&
        unit.totalHealth >= Math.min(11, threat.totalHealth))
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.agent.isScout
    && unit.squadIntent.canFight
    && (unit.zone != unit.agent.destinationFinal().zone || unit.agent.destinationFinal().zone.edges.exists(_.contains(unit.pixel)))
    && unit.matchups.threats.size == 1
    && unit.matchups.threats.forall(threat =>
      unit.canAttack(threat)
      && threat.unitClass.isWorker
      && unit.agent.destinationFinal().zone.edges.exists(_.contains(threat.pixel))
      && unit.totalHealth >= Math.min(11, threat.totalHealth)))

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    unit.agent.toAttack = unit.matchups.threats.headOption
    Commander.attack(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
