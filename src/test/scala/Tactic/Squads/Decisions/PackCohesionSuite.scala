package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class PackCohesionSuite extends AnyFunSuite {

  test("a small-army blade past two tiles walks, victim or not") {
    // Owner order (Crona scatter): at most six warriors out, a blade
    // past two tiles from the pack is lost - it rejoins instead of
    // dueling alone, even with a target in reach.
    assert(PackCohesion.earlyArmyUnits == 6)
    assert(PackCohesion.zealotStickTiles == 2.0)
    assert(PackCohesion.row(true, false, 3, 2.01, 5, retreating = false).contains("stick"))
    assert(PackCohesion.row(true, false, 6, 30.0, 5, retreating = false).contains("stick"))
    assert(PackCohesion.row(true, false, 0, 2.01, 0, retreating = false).contains("stick"))
    assert(PackCohesion.row(true, false, 3, 2.0, 0, retreating = false).isEmpty)
    assert(PackCohesion.row(true, false, 3, 0.0, 0, retreating = false).isEmpty)
    assert(PackCohesion.row(true, false, 7, 30.0, 0, retreating = false).contains("lonely"))
    assert(PackCohesion.row(false, false, 3, 30.0, 0, retreating = false).contains("lonely"))
    assert(PackCohesion.row(true, false, 3, 30.0, 0, retreating = true).isEmpty)
  }

  test("a small-army gun past eight tiles recalls, company or not") {
    // Owner order (Crona scatter): the early gun line has no split to
    // hold - past eight from the centroid the gun recalls, mates or not.
    assert(PackCohesion.dragoonRecallTiles == 8.0)
    assert(PackCohesion.row(false, true, 3, 8.01, 5, retreating = false).contains("recall"))
    assert(PackCohesion.row(false, true, 6, 30.0, 5, retreating = false).contains("recall"))
    assert(PackCohesion.row(false, true, 3, 8.0, 0, retreating = false).isEmpty)
    assert(PackCohesion.row(false, true, 7, 30.0, 0, retreating = false).contains("lonely"))
    assert(PackCohesion.row(false, false, 3, 30.0, 0, retreating = false).contains("lonely"))
    assert(PackCohesion.row(false, true, 3, 30.0, 0, retreating = true).isEmpty)
  }

  test("a lonely warrior past eight with no company walks, army or not") {
    // The company row: past eight with fewer than two mates inside four
    // the hull walks whatever the census says - a split line trading
    // alone donates the ball.
    assert(PackCohesion.lonelyTiles == 8.0)
    assert(PackCohesion.lonelyMateTiles == 4.0)
    assert(PackCohesion.lonelyMates == 2)
    assert(PackCohesion.row(false, false, 30, 8.01, 0, retreating = false).contains("lonely"))
    assert(PackCohesion.row(false, false, 30, 30.0, 1, retreating = false).contains("lonely"))
    assert(PackCohesion.row(false, false, 30, 8.0, 0, retreating = false).isEmpty)
    assert(PackCohesion.row(false, false, 30, 30.0, 2, retreating = false).isEmpty)
    assert(PackCohesion.row(false, false, 30, 0.0, 0, retreating = false).isEmpty)
    assert(PackCohesion.row(false, false, 30, 30.0, 0, retreating = true).isEmpty)
  }

  test("rows read in table order, first claim names the walk") {
    // A small-army lonely blade is a stick first: the rows converge on
    // one destination, the name tells which rule owned the frame.
    assert(PackCohesion.row(true, false, 3, 30.0, 0, retreating = false).contains("stick"))
    assert(PackCohesion.shouldRejoin(true, false, 3, 30.0, 0, retreating = false))
    assert( ! PackCohesion.shouldRejoin(true, false, 3, 1.0, 5, retreating = false))
  }

  test("the walk holds past the entry edge and releases at home") {
    // Rule 11: one latch for both phases - a hull breathing on an entry
    // edge walks through instead of trading the walk every other frame.
    assert(PackCohesion.rejoinArriveTiles == 1.5)
    val id = 77001
    assert(PackCohesion.holdRejoin(id, true, false, 3, 2.01, 5, retreating = false))
    assert(PackCohesion.holdRejoin(id, true, false, 3, 1.9, 5, retreating = false))
    assert( ! PackCohesion.holdRejoin(id, true, false, 3, 1.4, 5, retreating = false))
    assert( ! PackCohesion.holdRejoin(id, true, false, 3, 0.0, 5, retreating = false))
    val lonely = 77002
    assert(PackCohesion.holdRejoin(lonely, false, false, 30, 8.01, 0, retreating = false))
    assert(PackCohesion.holdRejoin(lonely, false, false, 30, 7.9, 0, retreating = false))
    assert( ! PackCohesion.holdRejoin(lonely, false, false, 30, 1.4, 0, retreating = false))
  }
}
