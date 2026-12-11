package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.FightFlow
import Micro.Actions.Combat.Decisioning.Skirmish.HandleEnemyCombatBuildings

/**
 * Behavior contract registry: every dispatched FightFlow stage names
 * the gate suite that pins its unit contract. Add a stage, add a row -
 * the set-equality below fails on either side until both match. Suicide
 * suites assert the behavior; gate suites assert WHO the behavior may
 * ever apply to. The phase table in FightFlow owns the dispatch order;
 * this suite owns the registry.
 */
class BehaviorCoverageSuite extends AnyFunSuite {

  private val fight: Map[String, Seq[String]] = Map(
    "AvoidEffects" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Avoid" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "StaticKeepOff" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Walk" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Aim" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Dodge" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "SlotReturn" -> Seq(
      "Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite",
      "Micro.Actions.Combat.Decisioning.Combat.Technique.SlotReturnStageSuite"),
    "Potshot" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "AlwaysAttack" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "DarkTemplarHunt" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "DragoonStand" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "DragoonCarrier" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "DragoonMineDefuse" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Rearguard" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Retreat" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Brawl" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Abuse" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "ContainFire" -> Seq("Micro.Actions.Combat.Decisioning.EngageStageGatesSuite"),
    "Hunt" -> Seq(
      "Micro.Actions.Combat.Decisioning.EngageStageGatesSuite",
      "Micro.Actions.Combat.Decisioning.HuntBehaviorSuite"),
    "AdvanceGate" -> Seq("Micro.Actions.Combat.Decisioning.EngageStageGatesSuite"),
    "ZealotLeash" -> Seq("Micro.Actions.Combat.Decisioning.EngageStageGatesSuite"),
    "ClusterRejoin" -> Seq(
      "Micro.Actions.Combat.Decisioning.EngageStageGatesSuite",
      "Tactic.Squads.Decisions.ClusterCohesionSuite"),
    "CooldownToSlot" -> Seq(
      "Micro.Actions.Combat.Decisioning.EngageStageGatesSuite",
      "Micro.Actions.Combat.Decisioning.Combat.Engage.CooldownToSlotDuelStageSuite"),
    "Push" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "ZealotRetreat" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "Scavenge" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "Formation" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "Volley" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "Kite" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "Close" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "ForceAttack" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "CoolingSlide" -> Seq(
      "Micro.Actions.Combat.Decisioning.DuelStageGatesSuite",
      "Micro.Actions.Combat.Decisioning.CoolingSlideBehaviorSuite"))

  private val static: Map[String, Seq[String]] = Map(
    "shells" -> Seq(
      "Micro.Actions.Combat.Decisioning.StaticKeepOffGatesSuite",
      "Micro.Actions.Combat.Maneuvering.ArtilleryKeepOffSuite"),
    "keep-off" -> Seq(
      "Micro.Actions.Combat.Decisioning.StaticKeepOffGatesSuite",
      "Micro.Actions.Combat.Decisioning.ScoutStaticKeepOffSuite"),
    "stand" -> Seq(
      "Micro.Actions.Combat.Decisioning.StaticKeepOffGatesSuite",
      "Micro.Actions.Combat.Decisioning.StaticStandoffSuite"))

  private def checkRegistry(staged: Set[String], table: Map[String, Seq[String]], registry: String): Unit = {
    val missing = staged -- table.keySet
    assert(missing.isEmpty, s"new $registry stages without a gate row: ${missing.mkString(", ")}")
    val stale = table.keySet -- staged
    assert(stale.isEmpty, s"gate rows without a $registry stage: ${stale.mkString(", ")}")
    table.values.flatten.toSeq.distinct.foreach(Class.forName)
  }

  test("every FightFlow stage states its unit contract") {
    checkRegistry(FightFlow.allStages.map(_.name).toSet, fight, "fight")
  }

  test("every static claim states its unit contract") {
    checkRegistry(HandleEnemyCombatBuildings.order.toSet, static, "static")
  }
}
