package Micro.Actions.Combat.Decisioning

import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit
import Micro.Actions.Combat.Decisioning.Combat.Engage.DuelGate
import Micro.Actions.Combat.Decisioning.Combat.Engage.{CloseDuelStage, CoolingSlideDuelStage, ForcedAttackDuelStage, FormationDuelStage, KiteDuelStage, VolleyDuelStage}

class DuelStageGatesSuite extends AnyFunSuite {

  test("forming is open to every warrior: the behavior gates the how") {
    TestKit.seedWorld()
    assert(FormationDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(FormationDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 2)))
  }

  test("formation never takes fliers: no slots, no march to them") {
    // Owner order (repeated): the Dress family lines ground hulls up -
    // fliers keep the march and their brains instead. WalkStage owns
    // advancing flier feet (it admits everything that can move), so
    // closing the door strands nothing.
    TestKit.seedWorld()
    assert( ! FormationDuelStage.enterCondition(TestKit.friendly(UnitType.Protoss_Observer, 11)))
    assert( ! FormationDuelStage.enterCondition(TestKit.friendly(UnitType.Protoss_Corsair, 12)))
    assert( ! FormationDuelStage.enterCondition(TestKit.friendly(UnitType.Protoss_Shuttle, 13)))
    // Ground gate unchanged (kite receipt needs live game state, so the
    // suite pins appliesToUnit for ground hulls in the row above).
  }

  test("dark templars never form up: the brain owns their feet") {
    // Owner order (BetaStar stop-start f8204/f9346): the dress
    // claiming ready frames alternated with the hunt - raiders
    // duel alone, like fliers, never pose in the line.
    TestKit.seedWorld()
    assert( ! FormationDuelStage.enterCondition(TestKit.friendly(UnitType.Protoss_Dark_Templar, 14)))
  }

  test("volleys plant for non-dancers: Wraiths and Mutalisks dance instead") {
    TestKit.seedWorld()
    assert(VolleyDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(VolleyDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
    assert( ! VolleyDuelStage.appliesToUnit(TestKit.friendly(UnitType.Zerg_Mutalisk, 3)))
  }

  test("kites and closes are owned by the duel, never by unit kind") {
    TestKit.seedWorld()
    assert(KiteDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(KiteDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
    assert(CloseDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 3)))
    assert(CloseDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 4)))
  }

  test("the forced attack is a fight leg: any hull may force, the window gates the how") {
    TestKit.seedWorld()
    assert(ForcedAttackDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(ForcedAttackDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
  }

  test("the kite stage owns the frame the verdict orders, permission or not") {
    // Owner order (ZDZD): the duel permission reads a different reach
    // picture than the shipped kite verdict - when the verdict says
    // yield and no safety veto stands, the gate never vetoes what the
    // verdict orders. Safety stays absolute: a vetoed hull never
    // claims, verdict or not.
    assert(DuelGate.claimsOnVerdict(permissionOpen = true, verdictWantsKite = false, safetyClear = true))
    assert(DuelGate.claimsOnVerdict(permissionOpen = true, verdictWantsKite = false, safetyClear = false))
    assert(DuelGate.claimsOnVerdict(permissionOpen = false, verdictWantsKite = true, safetyClear = true))
    assert( ! DuelGate.claimsOnVerdict(permissionOpen = false, verdictWantsKite = true, safetyClear = false))
    assert( ! DuelGate.claimsOnVerdict(permissionOpen = false, verdictWantsKite = false, safetyClear = true))
    assert( ! DuelGate.claimsOnVerdict(permissionOpen = false, verdictWantsKite = false, safetyClear = false))
  }

  test("safety reads arrival without vetoes, any veto stands the duel down") {
    // Owner order: pack arrival, outlier rally, forced drill and the
    // dragoon screen share one predicate - the permission and the
    // verdict fallback read the same vintage instead of disagreeing.
    val open = DuelGate.safetyClear(bladeArrival = true, outlier = false, forced = false, screened = false)
    assert(open == ((true, "arrival=true outlier=false forced=false screened=false")))
    assert( ! DuelGate.safetyClear(bladeArrival = false, outlier = false, forced = false, screened = false)._1)
    assert( ! DuelGate.safetyClear(bladeArrival = true, outlier = true, forced = false, screened = false)._1)
    assert( ! DuelGate.safetyClear(bladeArrival = true, outlier = false, forced = true, screened = false)._1)
    assert( ! DuelGate.safetyClear(bladeArrival = true, outlier = false, forced = false, screened = true)._1)
  }

  test("the terminal repositions whoever the duel leaves behind") {
    TestKit.seedWorld()
    assert(CoolingSlideDuelStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(CoolingSlideDuelStage.appliesToUnit(TestKit.friendly(UnitType.Zerg_Overlord, 2)))
  }
}
