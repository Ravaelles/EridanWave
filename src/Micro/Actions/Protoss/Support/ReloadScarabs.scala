package Micro.Actions.Protoss.Support

import Micro.Actions.UnitControl
import Lifecycle.With
import Micro.Actions.Action
import Micro.Actions.Transportation.RequestSafeLanding
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object ReloadScarabs extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.is(Protoss.Reaver)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.is(Protoss.Reaver) &&
      With.self.minerals >= Protoss.Scarab.mineralPrice
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  val maxScarabCount = 5
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.is(Protoss.Reaver)
    && With.self.minerals >= Protoss.Scarab.mineralPrice
  )

  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    val queued = Math.max(unit.trainingQueue.size, unit.bwapiUnit.getTrainingQueueCount)
    val needed = maxScarabCount - unit.scarabs - queued
    if (needed <= 0) return UnitControl.Declined

    if (unit.airlifted) {
      if (unit.matchups.framesOfSafety > 24 + With.reaction.agencyMax) {
        RequestSafeLanding(unit)
      }
    } else {
      Commander.buildScarab(unit, Math.min(needed, With.self.minerals / Protoss.Scarab.mineralPrice))
    }
    UnitControl.claimedIf(! unit.ready)
  }
}

