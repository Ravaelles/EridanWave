package Micro.Actions.Combat.Decisioning

import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit
import Micro.Actions.Combat.Decisioning.Combat.Technique.{AbuseStage, AimStage, AlwaysAttackStage, AvoidEffectsStage, AvoidStage, BrawlStage, DarkTemplarHuntStage, DodgeStage, DragoonCarrierStage, DragoonMineDefuseStage, DragoonStandStage, PotshotStage, RearguardStage, RetreatStage, SlotReturnStage, StaticKeepOffStage, WalkStage}

class TechniqueStageGatesSuite extends AnyFunSuite {

  test("live storms turn any mobile hull, never buildings") {
    TestKit.seedWorld()
    assert(AvoidEffectsStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(AvoidEffectsStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
    assert( ! AvoidEffectsStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 3)))
  }

  test("unseen killers turn grounded warriors, never the sky") {
    TestKit.seedWorld()
    assert(AvoidStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! AvoidStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
    assert( ! AvoidStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Corsair, 3)))
  }

  test("shells turn mobile ground hulls, never Reavers") {
    TestKit.seedWorld()
    assert(StaticKeepOffStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! StaticKeepOffStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Reaver, 2)))
    assert( ! StaticKeepOffStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Observer, 3)))
  }

  test("walking needs legs, aiming needs their absence") {
    TestKit.seedWorld()
    assert(WalkStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! WalkStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 2)))
    assert(AimStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 3)))
    assert( ! AimStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 4)))
  }

  test("dodging needs a mobile unboarded hull") {
    TestKit.seedWorld()
    assert(DodgeStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! DodgeStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 2)))
  }

  test("slot return is a mobile dragoon's walk, never a blade's or a building's") {
    TestKit.seedWorld()
    assert(SlotReturnStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! SlotReturnStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 2)))
    assert( ! SlotReturnStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 3)))
  }

  test("potshots claim the cadence for any hull the technique walks out") {
    TestKit.seedWorld()
    assert(PotshotStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(PotshotStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
  }

  test("always-attack answers for grounded warriors") {
    TestKit.seedWorld()
    assert(AlwaysAttackStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! AlwaysAttackStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
    assert( ! AlwaysAttackStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Corsair, 3)))
  }

  test("the templar hunt is a grounded warrior's job, never the prey's own") {
    TestKit.seedWorld()
    assert(DarkTemplarHuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! DarkTemplarHuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Reaver, 2)))
    assert( ! DarkTemplarHuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dark_Templar, 3)))
    assert( ! DarkTemplarHuntStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Corsair, 4)))
  }

  test("dragoon doctrines answer dragoons") {
    TestKit.seedWorld()
    assert(DragoonStandStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! DragoonStandStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 2)))
    assert(DragoonCarrierStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 3)))
    assert( ! DragoonCarrierStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 4)))
    assert(DragoonMineDefuseStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 5)))
    assert( ! DragoonMineDefuseStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 6)))
  }

  test("the rearguard is squad-owned: any hull may hold the line") {
    TestKit.seedWorld()
    assert(RearguardStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(RearguardStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
  }

  test("retreats walk out on legs") {
    TestKit.seedWorld()
    assert(RetreatStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! RetreatStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 2)))
  }

  test("brawls are for mobile melee, never for guns") {
    TestKit.seedWorld()
    assert(BrawlStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 1)))
    assert(BrawlStage.appliesToUnit(TestKit.friendly(UnitType.Zerg_Zergling, 2)))
    assert( ! BrawlStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 3)))
  }

  test("abuse is a whitelist: listed kiters only") {
    TestKit.seedWorld()
    assert(AbuseStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! AbuseStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 2)))
  }

  test("mop-up owns dressed frames with nothing left to dress for") {
    // Owner order (3Drag_v_Zealots closure): a dressed pack with no
    // visible enemy and no fresh trail roams instead of milling at
    // the terminus until the clock runs out - the dress keeps every
    // frame where contact or a fresh trail exists to form against.
    assert(WalkStage.mopUpOwnsUnclaimed(dressHeld = false, retreatHeld = false, hasVisibleEnemies = false, freshExists = false))
    assert(WalkStage.mopUpOwnsUnclaimed(dressHeld = true, retreatHeld = false, hasVisibleEnemies = false, freshExists = false))
    assert( ! WalkStage.mopUpOwnsUnclaimed(dressHeld = true, retreatHeld = false, hasVisibleEnemies = true, freshExists = false))
    assert( ! WalkStage.mopUpOwnsUnclaimed(dressHeld = true, retreatHeld = false, hasVisibleEnemies = false, freshExists = true))
    assert( ! WalkStage.mopUpOwnsUnclaimed(dressHeld = true, retreatHeld = true, hasVisibleEnemies = false, freshExists = false))
    assert( ! WalkStage.mopUpOwnsUnclaimed(dressHeld = false, retreatHeld = true, hasVisibleEnemies = false, freshExists = false))
  }
}
