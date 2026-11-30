package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class CanBreakThroughTanksSuite extends AnyFunSuite {

  test("the approach bills one blade per gun") {
    assert(CanBreakThroughTanks.remainingAfterApproach(dragoons = 16, tanks = 6) == 10)
    assert(CanBreakThroughTanks.remainingAfterApproach(dragoons = 6, tanks = 6) == 0)
    assert(CanBreakThroughTanks.remainingAfterApproach(dragoons = 3, tanks = 6) == -3)
  }

  test("survivors must outnumber the line 1.25-to-1 for the trade to pay") {
    assert(CanBreakThroughTanks.canBreakThrough(dragoons = 16, tanks = 6))
    assert(CanBreakThroughTanks.canBreakThrough(dragoons = 10, tanks = 4))
    assert( ! CanBreakThroughTanks.canBreakThrough(dragoons = 8, tanks = 6))
    assert( ! CanBreakThroughTanks.canBreakThrough(dragoons = 6, tanks = 6))
    assert( ! CanBreakThroughTanks.canBreakThrough(dragoons = 0, tanks = 6))
    assert( ! CanBreakThroughTanks.canBreakThrough(dragoons = 0, tanks = 0))
  }
}
