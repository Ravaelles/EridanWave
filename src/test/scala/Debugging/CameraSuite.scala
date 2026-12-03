package Debugging

import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit

class CameraSuite extends AnyFunSuite {

  test("the anchor is the lowest-ID alive warrior, never ammo or workers") {
    TestKit.seedWorld()
    // Owner order: the frame follows one veteran until it dies - IDs
    // only grow, so the anchor never jumps between living hulls.
    val zealotOld = TestKit.friendly(UnitType.Protoss_Zealot, 7)
    val zealotNew = TestKit.friendly(UnitType.Protoss_Zealot, 3)
    val dragoon = TestKit.friendly(UnitType.Protoss_Dragoon, 5)
    val probe = TestKit.friendly(UnitType.Protoss_Probe, 1)
    assert(Camera.anchorWarrior(Seq(zealotOld, zealotNew, dragoon, probe)).exists(_.id == 3))
    assert(Camera.anchorWarrior(Seq(probe)).isEmpty)
    assert(Camera.anchorWarrior(Seq.empty).isEmpty)
  }
}
