package Gameplans.Protoss.PvP

import org.scalatest.funsuite.AnyFunSuite

class PvPIdeasSuite extends AnyFunSuite {

  test("confirmed DT timing keeps the scouting arrival estimate instead of the late default") {
    // blind read: contained/proxy late defaults apply
    assert(PvPIdeas.expectedArrivalFrame(
      expectEarliest = false, dtConfirmed = false, containedOrProxy = false,
      earliest = 5000, lateOneBase = 10800, twoBase = 22200) == 22200)
    assert(PvPIdeas.expectedArrivalFrame(
      expectEarliest = false, dtConfirmed = false, containedOrProxy = true,
      earliest = 5000, lateOneBase = 10800, twoBase = 22200) == 10800)
    // early expectation or confirmed timing (Citadel/DT shown): scouting estimate wins
    assert(PvPIdeas.expectedArrivalFrame(
      expectEarliest = true, dtConfirmed = false, containedOrProxy = false,
      earliest = 5000, lateOneBase = 10800, twoBase = 22200) == 5000)
    assert(PvPIdeas.expectedArrivalFrame(
      expectEarliest = false, dtConfirmed = true, containedOrProxy = false,
      earliest = 5000, lateOneBase = 10800, twoBase = 22200) == 5000)
  }

  test("a shown Dark Templar starts Robotics now, whatever the schedule says") {
    assert(PvPIdeas.roboStartFrame(dtShownNow = true, scheduled = 20396, frame = 9000) == 9000)
    assert(PvPIdeas.roboStartFrame(dtShownNow = false, scheduled = 20396, frame = 9000) == 20396)
  }
}
