package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.Combat.Decisioning.Combat.Engage.{CloseDuelStage, ClusterRejoinStage, ContainFireStage, CoolingSlideDuelStage, ForcedAttackDuelStage, FormationDuelStage, KiteDuelStage, VolleyDuelStage}
import Micro.Actions.Combat.Decisioning.Combat.Technique.{AimStage, DragoonStandStage, ForceRallyToPackStage, RetreatStage, TopPriorityStage, WalkStage}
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
    // Dodge leg cut by the core-cut (owner order): the phase stays as a
    // concept (pre-gates, families), but only the top-priority reflexes
    // run in it - everything else moved to src-unused/.
    FightPhase.Dodge -> Vector(
      (TopPriorityStage, false)),
    FightPhase.Retreat -> Vector(
      (RetreatStage, false),
      (ForceRallyToPackStage, false)),
    FightPhase.Shoot -> Vector(
      (AimStage, false),
      (DragoonStandStage, false),
      (ContainFireStage, true),
      (VolleyDuelStage, true)),
    FightPhase.Kite -> Vector(
      (KiteDuelStage, true)),
    FightPhase.Dress -> Vector(
      (FormationDuelStage, true),
      (ClusterRejoinStage, true)),
    FightPhase.Close -> Vector(
      (CloseDuelStage, true),
      (ForcedAttackDuelStage, true)),
    FightPhase.March -> Vector(
      (WalkStage, false)))

  /** Every dispatched stage, for the registry and permission suites. */
  val allStages: Vector[BehaviorStage] =
    order.flatMap(_._2.map(_._1)) :+ CoolingSlideDuelStage
}
