package Micro.Coordination.Pushing

import org.scalatest.funsuite.AnyFunSuite

class DragoonMakeRoomSuite extends AnyFunSuite {

  test("a dying dragoon always gets the corridor, matchup aside") {
    assert(DragoonMakeRoom.dyingShields == 10)
    assert(DragoonMakeRoom.crowdTiles == 0.2)
    assert(DragoonMakeRoom.pressTiles == 2.2)
    assert(DragoonMakeRoom.needsRoom(shieldPoints = 9, meleeFoesNear = 0, pvpRules = false, zergRules = true))
    assert(DragoonMakeRoom.needsRoom(shieldPoints = 0, meleeFoesNear = 0, pvpRules = true, zergRules = false))
    assert(DragoonMakeRoom.needsRoom(shieldPoints = 9, meleeFoesNear = 0, pvpRules = false, zergRules = false))
    assert( ! DragoonMakeRoom.needsRoom(shieldPoints = 10, meleeFoesNear = 0, pvpRules = false, zergRules = true))
  }

  test("a healthy PvZ dragoon yields its corridor at three melee") {
    assert(DragoonMakeRoom.pressCountPvz == 3)
    assert(DragoonMakeRoom.needsRoom(shieldPoints = 80, meleeFoesNear = 3, pvpRules = false, zergRules = true))
    assert(DragoonMakeRoom.needsRoom(shieldPoints = 80, meleeFoesNear = 9, pvpRules = false, zergRules = true))
    assert( ! DragoonMakeRoom.needsRoom(shieldPoints = 80, meleeFoesNear = 2, pvpRules = false, zergRules = true))
    assert( ! DragoonMakeRoom.needsRoom(shieldPoints = 80, meleeFoesNear = 3, pvpRules = false, zergRules = false))
  }

  test("a healthy PvP dragoon yields its corridor at two melee") {
    assert(DragoonMakeRoom.pressCountPvp == 2)
    assert(DragoonMakeRoom.needsRoom(shieldPoints = 80, meleeFoesNear = 2, pvpRules = true, zergRules = false))
    assert(DragoonMakeRoom.needsRoom(shieldPoints = 80, meleeFoesNear = 7, pvpRules = true, zergRules = false))
    assert( ! DragoonMakeRoom.needsRoom(shieldPoints = 80, meleeFoesNear = 1, pvpRules = true, zergRules = false))
    assert( ! DragoonMakeRoom.needsRoom(shieldPoints = 80, meleeFoesNear = 2, pvpRules = false, zergRules = false))
  }
}
