package Micro.Actions.Combat.Decisioning

import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit
import Micro.Actions.Combat.Decisioning.Combat.Technique.{AimStage, DragoonStandStage, ForceRallyToPackStage, RetreatStage, TopPriorityStage, WalkStage}

class TechniqueStageGatesSuite extends AnyFunSuite {

  test("top priority answers for every hull: survival outranks everything") {
    TestKit.seedWorld()
    assert(TopPriorityStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(TopPriorityStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 2)))
  }

  test("walking needs legs, aiming needs their absence") {
    TestKit.seedWorld()
    assert(WalkStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! WalkStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 2)))
    assert(AimStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 3)))
    assert( ! AimStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 4)))
  }

  test("dragoon doctrines answer dragoons") {
    TestKit.seedWorld()
    assert(DragoonStandStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! DragoonStandStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 2)))
  }

  test("retreats walk out on legs") {
    TestKit.seedWorld()
    assert(RetreatStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert( ! RetreatStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 2)))
  }

  test("only the line force-rallies home") {
    // Owner order (Crona scatter): scattered line warriors walk the
    // centroid instead of dueling alone - workers and buildings keep
    // their own orders.
    TestKit.seedWorld()
    assert(ForceRallyToPackStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 1)))
    assert(ForceRallyToPackStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 2)))
    assert( ! ForceRallyToPackStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 3)))
    assert( ! ForceRallyToPackStage.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 4)))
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
