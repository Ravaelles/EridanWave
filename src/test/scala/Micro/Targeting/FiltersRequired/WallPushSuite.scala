package Micro.Targeting.FiltersRequired

import org.scalatest.funsuite.AnyFunSuite

class WallPushSuite extends AnyFunSuite {

  test("a healthy gun pushes past a far cannon, never into one weak") {
    // Owner order (PvP wall-in): fresh shields plus hull, or a clear
    // local advantage - a naked push into Cannon reach donates the
    // hull, an advantaged pack focuses the gun down instead.
    assert(WallPush.cannonKeepOutTiles == 7.15)
    assert(WallPush.freshShieldsWound == 14)
    assert(WallPush.hullFloorHp == 80)
    assert(WallPush.mayPush(shieldWound = 14, totalHp = 80, nearestCannonTiles = 7.16, advantaged = false))
    assert( ! WallPush.mayPush(shieldWound = 15, totalHp = 180, nearestCannonTiles = 99.0, advantaged = true))
    assert( ! WallPush.mayPush(shieldWound = 0, totalHp = 79, nearestCannonTiles = 99.0, advantaged = false))
    assert( ! WallPush.mayPush(shieldWound = 0, totalHp = 180, nearestCannonTiles = 7.15, advantaged = false))
    assert(WallPush.mayPush(shieldWound = 0, totalHp = 180, nearestCannonTiles = 7.15, advantaged = true))
    assert(WallPush.mayPush(shieldWound = 0, totalHp = 79, nearestCannonTiles = 99.0, advantaged = true))
  }

  test("advantage needs twice the local skim, emptiness reads as even") {
    assert(WallPush.advantaged(usSkim = 200.0, foeSkim = 100.0))
    assert( ! WallPush.advantaged(usSkim = 199.0, foeSkim = 100.0))
    assert(WallPush.advantaged(usSkim = 0.0, foeSkim = 0.0))
  }
}
