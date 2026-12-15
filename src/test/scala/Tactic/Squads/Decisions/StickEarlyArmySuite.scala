package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class StickEarlyArmySuite extends AnyFunSuite {

  test("a small-army zealot past two tiles walks the centroid, victim or not") {
    // Owner order (Crona scatter): at most six warriors out, a blade
    // past two tiles from the pack is lost - it rejoins instead of
    // dueling alone, even with a target in reach.
    assert(StickEarlyArmy.earlyArmyUnits == 6)
    assert(StickEarlyArmy.zealotStickTiles == 2.0)
    assert(StickEarlyArmy.sticksZealot(isZealot = true, combatUnits = 3, distCentroidTiles = 2.01))
    assert(StickEarlyArmy.sticksZealot(isZealot = true, combatUnits = 6, distCentroidTiles = 30.0))
    assert(StickEarlyArmy.sticksZealot(isZealot = true, combatUnits = 0, distCentroidTiles = 2.01))
    assert( ! StickEarlyArmy.sticksZealot(isZealot = true, combatUnits = 3, distCentroidTiles = 2.0))
    assert( ! StickEarlyArmy.sticksZealot(isZealot = true, combatUnits = 3, distCentroidTiles = 0.0))
    assert( ! StickEarlyArmy.sticksZealot(isZealot = true, combatUnits = 7, distCentroidTiles = 30.0))
    assert( ! StickEarlyArmy.sticksZealot(isZealot = false, combatUnits = 3, distCentroidTiles = 30.0))
  }

  test("a small-army dragoon past eight tiles walks the centroid, mates or not") {
    // Owner order (Crona scatter): the early gun line has no split to
    // hold - past eight from the centroid the gun recalls, company or
    // not. Scattered mid-game packs keep the lonely-gun rally instead.
    assert(StickEarlyArmy.dragoonRecallTiles == 8.0)
    assert(StickEarlyArmy.recallsDragoon(isDragoon = true, combatUnits = 3, distCentroidTiles = 8.01))
    assert(StickEarlyArmy.recallsDragoon(isDragoon = true, combatUnits = 6, distCentroidTiles = 30.0))
    assert( ! StickEarlyArmy.recallsDragoon(isDragoon = true, combatUnits = 3, distCentroidTiles = 8.0))
    assert( ! StickEarlyArmy.recallsDragoon(isDragoon = true, combatUnits = 7, distCentroidTiles = 30.0))
    assert( ! StickEarlyArmy.recallsDragoon(isDragoon = false, combatUnits = 3, distCentroidTiles = 30.0))
  }
}
