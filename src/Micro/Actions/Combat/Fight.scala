package Micro.Actions.Combat

import Micro.Actions.UnitControl
import Lifecycle.With
import Micro.Actions.Action
import Micro.Actions.Basic.WorkerCombatSupport
import Micro.Agency.Commander
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Actions.Combat.Maneuvering.{WorkerAvoidDT, WorkerDarkTemplarFlee, WorkerDefendBuildings}
import Micro.Actions.Combat.Maneuvering.StaticDefenseRepel
import Micro.Actions.Combat.Maneuvering.Stealth
import Micro.Actions.Combat.Decisioning.Actions.{Cast, Follow, Root}
import Micro.Actions.Combat.Decisioning.Combat.Dress.ForceRallyToPackBehavior
import Micro.Actions.Combat.Decisioning.Combat.Shared.EngageCore
import Micro.Actions.Combat.Spells.Terran.Stim
import Micro.Actions.Combat.Tactics._
import Micro.Actions.Combat.Tactics.Bunker._
import Micro.Actions.Combat.Tactics.Potshots._
import Micro.Actions.Protoss.Air.BeFlier
import Micro.Actions.Protoss.Arbiter.BeArbiter
import Micro.Actions.Protoss.DarkTemplar.BeDarkTemplar
import Micro.Actions.Protoss.Zealot.{BeRushingZealot, BeZealotVsZealot}
import Micro.Actions.Protoss.Carrier.BeCarrier
import ProxyBwapi.Races.Protoss
import Micro.Actions.Protoss.ReaverShuttle.BeReaver
import Micro.Actions.Terran.{BeCombatSCV, BeVulture}
import Micro.Actions.Zerg.BeMutalisk
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Fight extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = (unit.canAttack || unit.canMove) && ! unit.unitClass.isDetector
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    (unit.canAttack || unit.canMove) && ! unit.agent.isScout && ! unit.unitClass.isDetector
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  // Detectors cannot shoot: BeDetector drives them instead of a combat chain.
  override def allowed(unit: FriendlyUnitInfo): Boolean = (unit.canAttack || unit.canMove) && ! unit.agent.isScout && ! unit.unitClass.isDetector

  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Templar on the line first: a visible blade near a worker owns the
    // frame through the dedicated move-away manager, never through
    // Retreat - the shortest line out, supported or not.
    if (unit.unitClass.isWorker && WorkerAvoidDT.run(unit)) return UnitControl.Claimed

    if (unit.unitClass.isWorker && WorkerDefendBuildings.run(unit)) return UnitControl.Claimed

    if (unit.unitClass.isWorker && WorkerDarkTemplarFlee.run(unit)) return UnitControl.Claimed

    // Miners are not a combat squad. Without a fighting warrior nearby to
    // anchor them, they withdraw instead of trading alone after the army
    // has disengaged (worker rushes opt out explicitly).
    if (unit.unitClass.isWorker
      && With.blackboard.workerRushers() == 0
      && ! WorkerCombatSupport.supported(unit)) {
      Retreat(unit)

      return UnitControl.Claimed
    }

    // Early exit (F8): Action.act already gates every later specialist
    // on readiness, so this only stops spending calls and timing on
    // specialists that cannot run this frame - no claim, no work.
    // Break at the first claim, exactly like the dispatcher: a direct
    // order past the engaged window must not let the next specialist
    // double-order unchecked. OccupyBunker stays last after combat,
    // and the worker exceptions above keep their early returns.
    if (Follow(unit)) return UnitControl.Claimed
    if (StrategicNuke(unit)) return UnitControl.Claimed
    if (Cast(unit)) return UnitControl.Claimed
    if (Spot(unit)) return UnitControl.Claimed
    if (Stim(unit)) return UnitControl.Claimed
    if (EmergencyBunk(unit)) return UnitControl.Claimed
    if (Root(unit)) return UnitControl.Claimed
    if (BeFlier(unit)) return UnitControl.Claimed
    if (BeCombatSCV(unit)) return UnitControl.Claimed
    if (BeVulture(unit)) return UnitControl.Claimed
    // Wounded-blade kite (owner order, Steamhammer lings): ahead
    // of the rush brain - a wounded PvZ zealot on a cooling gun
    // steps out of the ling swipe instead of trading through it
    // (zero kite labels in the Steamhammer trace: the rush brain
    // owned every early zealot frame and the duel phases never
    // consulted the core in base-defense states).
    if (EngageCore.runBladeKite(unit)) return UnitControl.Claimed
    // Cohesion outranks the rush (owner order, BetaStar spread):
    // a recall verdict claims the blade before the rush brain can
    // sprint it a dozen-plus tiles ahead of the dragoon core -
    // ForceRally first, rush second, never the reverse.
    if (Protoss.Zealot(unit) && ForceRallyToPackBehavior.run(unit, unit.agent.combat)) return UnitControl.Claimed
    if (BeRushingZealot(unit)) return UnitControl.Claimed
    if (BeZealotVsZealot(unit)) return UnitControl.Claimed
    if (BeDarkTemplar(unit)) return UnitControl.Claimed
    if (BeCarrier(unit)) return UnitControl.Claimed
    if (BeArbiter(unit)) return UnitControl.Claimed
    if (BeReaver(unit)) return UnitControl.Claimed
    if (BeMutalisk(unit)) return UnitControl.Claimed
    if (Recharge(unit)) return UnitControl.Claimed
    if (Bust(unit)) return UnitControl.Claimed
    if (Stealth(unit)) return UnitControl.Claimed
    if (StaticDefenseRepel(unit)) return UnitControl.Claimed

    unit.agent.combat.perform(unit)
    if ( ! unit.ready) return UnitControl.Claimed

    OccupyBunker(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
