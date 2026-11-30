package Micro.Actions.Basic

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Zerg
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?

object Rally extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.unitClass.isBuilding && unit.unitClass.trainsGroundUnits
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    With.framesSince(unit.lastSetRally) > 24 * ?(unit.unitClass.producesLarva, 15, 1) &&
      unit.unitClass.isBuilding &&
      unit.unitClass.trainsGroundUnits &&
      unit.canDoAnything
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    With.framesSince(unit.lastSetRally) > 24 * ?(unit.unitClass.producesLarva, 15, 1)
    && unit.unitClass.isBuilding
    && unit.unitClass.trainsGroundUnits
    && unit.canDoAnything
  )
  
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    var shouldRallyToMinerals = false
    
    if (unit.unitClass.isTownHall) {
      if (unit.unitClass.producesLarva) {
        val nearbyUnits = With.units.inTileRectangle(unit.tileArea.expand(2, 2))
        val nearbyEggs = nearbyUnits.filter(Zerg.Egg)
        val soonestEgg = Maff.minBy(nearbyEggs)(_.remainingCompletionFrames)
        if (soonestEgg.exists(_.friendly.exists(_.buildType.isWorker))) {
          shouldRallyToMinerals = true
        }
      } else {
        shouldRallyToMinerals = true
      }
    }
    
    if (shouldRallyToMinerals) {
      unit.base.map(_.heart.center).foreach(Commander.rally(unit, _))

      return UnitControl.Claimed
    }

    Commander.rally(unit, With.scouting.enemyHome.center)
    UnitControl.Claimed
  }
}

