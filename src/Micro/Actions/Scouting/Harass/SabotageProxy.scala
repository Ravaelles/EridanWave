package Micro.Actions.Scouting.Harass

import Micro.Actions.UnitControl
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object SabotageProxy extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canAttackGround
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.agent.isScout &&
      unit.squadIntent.canFight &&
      unit.canAttackGround &&
      unit.matchups.targets.exists(_.proxied)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.agent.isScout
    && unit.squadIntent.canFight
    && unit.canAttackGround
    && unit.matchups.targets.exists(_.proxied))

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    unit.agent.toAttack = Maff.minBy(unit.matchups.targets.view.filter(u => u.unitClass.isBuilding || (u.unitClass.isWorker && u.visible)))(_.unitClass.maxTotalHealth)
    if (unit.matchups.threats.forall(threat =>
      threat.framesToGetInRange(unit) > 12
      || (threat.unitClass.isWorker
        && (threat.totalHealth <= unit.totalHealth
          || unit.agent.toAttack.exists(b =>
            Math.max(15 + threat.pixelRangeAgainst(unit), b.pixelDistanceEdge(unit)) < threat.pixelsToGetInRange(unit)))))) {
      Commander.attack(unit)
    }
    Retreat.delegate(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
