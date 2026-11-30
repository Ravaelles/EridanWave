package Micro.Actions.Scouting.Harass

import Micro.Actions.UnitControl
import Lifecycle.With
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Targeting.Target
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object DroneWarfare extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.squadIntent.toScoutTiles.nonEmpty &&
      unit.squadIntent.canFight &&
      With.blackboard.droneWarfare()
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.squadIntent.toScoutTiles.nonEmpty
    && unit.squadIntent.canFight
    && With.blackboard.droneWarfare())

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    Target.choose(unit)
    Commander.attack(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
