package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.Combat.Decisioning.Combat.Engage.{AdvanceGateStage, CloseDuelStage, ClusterRejoinStage, ContainFireStage, CoolingSlideDuelStage, CooldownToSlotDuelStage, ForcedAttackDuelStage, FormationDuelStage, HuntStage, KiteDuelStage, PushDuelStage, ScavengeDuelStage, VolleyDuelStage, ZealotLeashStage}
import Micro.Actions.Combat.Decisioning.Combat.Technique.{AbuseStage, AimStage, AlwaysAttackStage, AvoidEffectsStage, AvoidStage, BrawlStage, DarkTemplarHuntStage, DodgeStage, DragoonCarrierStage, DragoonMineDefuseStage, DragoonStandStage, PotshotStage, RearguardStage, RetreatStage, SlotReturnStage, StaticKeepOffStage, WalkStage, ZealotRetreatStage}
import Micro.Actions.Combat.Decisioning.BehaviorStage

import Micro.Actions.BehaviorContract
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object FightFlow extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Phase table: the whole duel dispatch on one screen. Each entry
   * names its stage plus which advance it reads (technique-origin
   * stages keep the technique advance, duel-origin stages the duel
   * advance - the two computations disagree on far-wait and posture
   * corners, and unifying them is a separate unit). First claim wins
   * across phases and inside them. March-owned feet (Walk technique)
   * run Dodge plus March only - the march gait never duels past its
   * victims, exactly like the old Walk-first order.
   */
  val order: Vector[(FightPhase, Vector[(BehaviorStage, Boolean)])] = Vector(
    FightPhase.Dodge -> Vector(
      (AvoidEffectsStage, false),
      (AvoidStage, false),
      (StaticKeepOffStage, false),
      (DodgeStage, false),
      (SlotReturnStage, false)),
    FightPhase.CrucialShoot -> Vector(
      (AlwaysAttackStage, false)),
    FightPhase.Retreat -> Vector(
      (PotshotStage, false),
      (RearguardStage, false),
      (RetreatStage, false)),
    FightPhase.Shoot -> Vector(
      (AimStage, false),
      (DragoonStandStage, false),
      (ContainFireStage, true),
      (VolleyDuelStage, true)),
    FightPhase.Search -> Vector(
      (DarkTemplarHuntStage, false),
      (HuntStage, true)),
    FightPhase.Kite -> Vector(
      (KiteDuelStage, true)),
    FightPhase.Dress -> Vector(
      (AbuseStage, false),
      (FormationDuelStage, true),
      (ClusterRejoinStage, true)),
    FightPhase.Close -> Vector(
      (DragoonCarrierStage, false),
      (DragoonMineDefuseStage, false),
      (ZealotLeashStage, true),
      (ZealotRetreatStage, true),
      (BrawlStage, false),
      (PushDuelStage, true),
      (ScavengeDuelStage, true),
      // AB-cooldownto-slot-on-temporary: re-enabled for the ZealDrag A/B.
      (CooldownToSlotDuelStage, true),
      (CloseDuelStage, true),
      (ForcedAttackDuelStage, true)),
    FightPhase.March -> Vector(
      (WalkStage, false),
      (AdvanceGateStage, true)))

  /** Every dispatched stage, for the registry and permission suites. */
  val allStages: Vector[BehaviorStage] =
    order.flatMap(_._2.map(_._1)) :+ CoolingSlideDuelStage
}
