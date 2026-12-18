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
    "TopPriority" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Walk" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "Retreat" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "ForceRally" -> Seq("Micro.Actions.Combat.Decisioning.TechniqueStageGatesSuite"),
    "EngageCore" -> Seq("Micro.Actions.Combat.Decisioning.Combat.Shared.EngageCoreSuite"),
    "ClusterRejoin" -> Seq(
      "Micro.Actions.Combat.Decisioning.EngageStageGatesSuite",
      "Tactic.Squads.Decisions.ClusterCohesionSuite"),
    "Formation" -> Seq("Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"),
    "CoolingSlide" -> Seq(
      "Micro.Actions.Combat.Decisioning.DuelStageGatesSuite"))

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
