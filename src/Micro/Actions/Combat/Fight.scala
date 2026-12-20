package Micro.Actions.Combat

import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.{Cast, Follow, Root}
import Micro.Actions.Combat.Maneuvering.Stealth
import Micro.Actions.Combat.Spells.Stim
import Micro.Actions.Combat.Tactics._
import Micro.Actions.Protoss._
import Micro.Actions.Terran.{BeCombatSCV, BeVulture}
import Micro.Actions.Zerg.BeMutalisk
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Fight extends Action {

  override def allowed(unit: FriendlyUnitInfo): Boolean = (unit.canAttack || unit.canMove) && ! unit.agent.isScout

  override def perform(unit: FriendlyUnitInfo): Unit = {
    // Generic frame entry (all races)
    Follow(unit)
    StrategicNuke(unit) // Terran: nuclear strike
    Cast(unit)
    Spot(unit)
    Stim(unit) // Terran: stim pack
    EmergencyBunk(unit) // Terran: emergency bunker
    Root(unit)
    BeFlier(unit) // generic air (lives in the Protoss.Air package)
    // Terran brains
    BeCombatSCV(unit)
    BeVulture(unit)
    // Protoss brains
    BeRushingZealot(unit)
    BeZealotVsZealot(unit)
    BeDragoonVsSlowlot(unit)
    BeDarkTemplar(unit)
    BeCarrier(unit)
    BeArbiter(unit)
    BeReaver(unit)
    // Zerg brains
    BeMutalisk(unit)
    // Generic tail
    Recharge(unit)
    Bust(unit)
    Stealth(unit)
    unit.agent.combat.perform(unit)
    OccupyBunker(unit) // Terran: bunker occupation
  }
}
