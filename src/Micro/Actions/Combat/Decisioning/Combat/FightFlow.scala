package Micro.Actions.Combat.Decisioning.Combat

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
      (TechniquePipeline.AvoidEffectsStage, false),
      (TechniquePipeline.AvoidStage, false),
      (TechniquePipeline.StaticKeepOffStage, false),
      (TechniquePipeline.DodgeStage, false)),
    FightPhase.CrucialShoot -> Vector(
      (TechniquePipeline.AlwaysAttackStage, false)),
    FightPhase.Retreat -> Vector(
      (TechniquePipeline.PotshotStage, false),
      (TechniquePipeline.RearguardStage, false),
      (TechniquePipeline.RetreatStage, false)),
    FightPhase.Shoot -> Vector(
      (TechniquePipeline.AimStage, false),
      (TechniquePipeline.DragoonStandStage, false),
      (EngagePipeline.ContainFireStage, true),
      (EngagePipeline.VolleyDuelStage, true)),
    FightPhase.Search -> Vector(
      (TechniquePipeline.DarkTemplarHuntStage, false),
      (EngagePipeline.HuntStage, true)),
    FightPhase.Kite -> Vector(
      (EngagePipeline.KiteDuelStage, true)),
    FightPhase.Dress -> Vector(
      (TechniquePipeline.AbuseStage, false),
      (EngagePipeline.FormationDuelStage, true),
      (EngagePipeline.ClusterRejoinStage, true)),
    FightPhase.Close -> Vector(
      (TechniquePipeline.DragoonCarrierStage, false),
      (TechniquePipeline.DragoonMineDefuseStage, false),
      (EngagePipeline.ZealotLeashStage, true),
      (TechniquePipeline.BrawlStage, false),
      (EngagePipeline.PushDuelStage, true),
      (EngagePipeline.ScavengeDuelStage, true),
      (EngagePipeline.CloseDuelStage, true),
      (EngagePipeline.ForcedAttackDuelStage, true)),
    FightPhase.March -> Vector(
      (TechniquePipeline.WalkStage, false),
      (EngagePipeline.AdvanceGateStage, true)))

  /** Every dispatched stage, for the registry and permission suites. */
  val allStages: Vector[BehaviorStage] =
    order.flatMap(_._2.map(_._1)) :+ EngagePipeline.CoolingSlideDuelStage
}
