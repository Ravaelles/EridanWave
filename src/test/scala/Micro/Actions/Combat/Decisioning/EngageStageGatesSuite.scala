package Micro.Actions.Combat.Decisioning

import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit
import Micro.Actions.Combat.Decisioning.Combat.Engage.{AdvanceGateStage, ClusterRejoinStage, ContainFireStage, CooldownToSlotDuelStage, HuntStage, ZealotLeashStage}

/**
 * Engage-pipeline gate tests: every stage states up front which units
 * it ever applies to, before any map, target or verdict is read. The
 * run keeps its own checks for direct callers; the stage gate is the
 * reviewed contract the dispatch obeys.
 */
class EngageStageGatesSuite extends AnyFunSuite {

  test("contain fire is ungated by unit: the vote and the target gate the shot") {
    TestKit.seedWorld()
    assert(ContainFireStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(ContainFireStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
  }

  test("only mobile warriors hunt, never Reavers") {
    TestKit.seedWorld()
    assert(HuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(HuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 2)))
    assert( ! HuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 3)))
    assert( ! HuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Reaver, 4)))
    assert( ! HuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 5)))
  }

  test("the advance gate is the march's own gait: every hull") {
    TestKit.seedWorld()
    assert(AdvanceGateStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(AdvanceGateStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
  }

  test("only blades answer the leash") {
    TestKit.seedWorld()
    assert(ZealotLeashStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 1)))
    assert( ! ZealotLeashStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 2)))
  }

  test("only warriors rejoin the cluster") {
    TestKit.seedWorld()
    assert(ClusterRejoinStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 1)))
    assert( ! ClusterRejoinStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
  }

  test("only mobile dragoons rejoin their slot on cooldown") {
    TestKit.seedWorld()
    assert(CooldownToSlotDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! CooldownToSlotDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
  }
}
