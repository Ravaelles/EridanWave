package Micro.Actions.Combat

import Lifecycle.With
import Micro.Actions.Action
import Micro.Actions.Basic.WorkerCombatSupport
import Micro.Actions.Combat.Decisionmaking.{Cast, Follow, Root}
import Micro.Actions.Combat.Maneuvering.{AlwaysAttackInRange, AvoidDarkTemplar, AvoidLurkers, Retreat, Stealth, WorkerAvoidDT}
import Micro.Actions.Combat.Spells.Stim
import Micro.Actions.Combat.Tactics._
import Micro.Actions.Protoss._
import Micro.Actions.Terran.{BeCombatSCV, BeVulture}
import Micro.Actions.Zerg.BeMutalisk
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Fight extends Action {

  override def allowed(unit: FriendlyUnitInfo): Boolean = (unit.canAttack || unit.canMove) && ! unit.agent.isScout

  override def perform(unit: FriendlyUnitInfo): Unit = {
    // Unseen-killer dodges claim their frames first; storm dodge stays in Combat.tryDodge above.
    if (unit.isWorker && WorkerAvoidDT.run(unit)) return

    // Miners are not a combat squad: unsupported workers withdraw
    // instead of trading alone after the army disengages (worker
    // rushes opt out explicitly).
    if (unit.isWorker && With.blackboard.workerRushers() == 0 && ! WorkerCombatSupport.supported(unit)) {
      Retreat(unit)

      return
    }

    AvoidDarkTemplar.act(unit)
    AvoidLurkers.act(unit)
    if (AlwaysAttackInRange.run(unit)) return

    Follow(unit)
    StrategicNuke(unit)
    Cast(unit)
    Spot(unit)
    Stim(unit)
    EmergencyBunk(unit)
    Root(unit)
    BeFlier(unit)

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
    Recharge(unit)
    DuelCommit(unit)

    // Zerg brains
    BeMutalisk(unit)

    // Generic tail
    Bust(unit)
    Stealth(unit)
    unit.agent.combat.perform(unit)
    OccupyBunker(unit)
  }
}
