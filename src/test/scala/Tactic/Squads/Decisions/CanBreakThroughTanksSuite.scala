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

  test("inside seven tiles the pack assaults on 1.5-to-1 heads or 90% eval") {
    assert(CanBreakThroughTanks.canAssaultLocal(dragoons = 2, zealots = 1, tanks = 2, confidence01 = 0.5))
    assert(CanBreakThroughTanks.canAssaultLocal(dragoons = 3, zealots = 0, tanks = 2, confidence01 = 0.5))
    assert( ! CanBreakThroughTanks.canAssaultLocal(dragoons = 2, zealots = 0, tanks = 2, confidence01 = 0.5))
    assert(CanBreakThroughTanks.canAssaultLocal(dragoons = 1, zealots = 0, tanks = 2, confidence01 = 0.9))
    assert( ! CanBreakThroughTanks.canAssaultLocal(dragoons = 1, zealots = 0, tanks = 2, confidence01 = 0.89))
    assert( ! CanBreakThroughTanks.canAssaultLocal(dragoons = 0, zealots = 0, tanks = 2, confidence01 = 1.0))
    assert( ! CanBreakThroughTanks.canAssaultLocal(dragoons = 3, zealots = 3, tanks = 0, confidence01 = 0.5))
  }
}
