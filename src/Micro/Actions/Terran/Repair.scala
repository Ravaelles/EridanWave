package Micro.Actions.Terran

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Repair extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Terran.SCV(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Terran)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Terran.SCV(unit) && unit.squadIntent.toHeal.exists(t => t.hitPoints < t.unitClass.maxTotalHealth)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = Terran.SCV(unit) && unit.squadIntent.toHeal.exists(t => t.hitPoints < t.unitClass.maxTotalHealth)
  
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    if (unit.loaded) {
      unit.transport.foreach(Commander.unload(_, unit))

      return UnitControl.claimedIf(! unit.ready)
    }

    unit.squadIntent.toHeal.foreach(patient =>
      if (patient.hitPoints < patient.unitClass.maxHitPoints) {
        Commander.repair(unit, patient)
      } else {
        unit.agent.decision.set(patient.pixel.project(unit.pixel, 48))
        Commander.move(unit)
      })
    UnitControl.claimedIf(! unit.ready)
  }
}

