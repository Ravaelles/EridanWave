package Micro.Agency

import org.scalatest.funsuite.AnyFunSuite

class OrderContinueSuite extends AnyFunSuite {

  test("a far goal on the current heading holds its course") {
    assert(OrderContinue.holdsCourse(distTiles = 50.0, headingAligned = true))
    assert(OrderContinue.holdsCourse(distTiles = 4.01, headingAligned = true))
    assert( ! OrderContinue.holdsCourse(distTiles = 50.0, headingAligned = false))
  }

  test("a near goal never cruises: arrival owns it") {
    assert( ! OrderContinue.holdsCourse(distTiles = 4.0, headingAligned = true))
    assert( ! OrderContinue.holdsCourse(distTiles = 0.5, headingAligned = true))
  }

  test("a frozen hull never continues: re-issue instead of sleeping on a stale point") {
    // 1DragWounded f434-476: a 178px move goal with a stale order kept
    // the hull sleeping through volley windows (hold-gap dedup) while
    // the chaser closed in - the unit had not moved for two frames but
    // counted as "continuing". Immobile hulls keep today's coast.
    assert(OrderContinue.continuesMove(orderIsMove = true, movedRecently = true, orderNearGoal = true, holdsCourse = false))
    assert(OrderContinue.continuesMove(orderIsMove = true, movedRecently = true, orderNearGoal = false, holdsCourse = true))
    assert( ! OrderContinue.continuesMove(orderIsMove = false, movedRecently = true, orderNearGoal = true, holdsCourse = true))
    assert( ! OrderContinue.continuesMove(orderIsMove = true, movedRecently = false, orderNearGoal = true, holdsCourse = true))
    assert( ! OrderContinue.continuesMove(orderIsMove = true, movedRecently = true, orderNearGoal = false, holdsCourse = false))
  }
}
