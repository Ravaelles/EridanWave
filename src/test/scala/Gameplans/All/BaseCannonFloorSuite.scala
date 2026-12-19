package Gameplans.All

import org.scalatest.funsuite.AnyFunSuite

class BaseCannonFloorSuite extends AnyFunSuite {

  test("every base holds two cannons; a rich bank raises every base to three") {
    // Owner order: with thousands banked no expansion stood
    // cannonless - every base holds at least two Photon Cannons,
    // and at a thousand-plus minerals at least three.
    assert(BaseCannonFloor.floorCannons == 2)
    assert(BaseCannonFloor.richCannons == 3)
    assert(BaseCannonFloor.richMinerals == 1000.0)
    assert(BaseCannonFloor.wanted(minerals = 0.0) == 2)
    assert(BaseCannonFloor.wanted(minerals = 999.0) == 2)
    assert(BaseCannonFloor.wanted(minerals = 1000.0) == 3)
    assert(BaseCannonFloor.wanted(minerals = 6000.0) == 3)
  }
}
