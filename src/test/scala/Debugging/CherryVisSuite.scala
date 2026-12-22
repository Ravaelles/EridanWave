package Debugging

import org.scalatest.funsuite.AnyFunSuite

class CherryVisSuite extends AnyFunSuite {

  test("buildings never record a first-seen (owner order)") {
    assert( ! Debugging.CherryVis.CherryVis.shouldRecordFirstSeen(isBuilding = true))
    assert(Debugging.CherryVis.CherryVis.shouldRecordFirstSeen(isBuilding = false))
  }

  test("deferred records re-defer inside the walk-out radius, capped") {
    assert(Debugging.CherryVis.CherryVis.firstSeenWalkoutPx == 25)
    assert(Debugging.CherryVis.CherryVis.firstSeenMaxDeferFrames == 240)
    // still at the producer crowd point: re-defer
    assert(Debugging.CherryVis.CherryVis.shouldRedefer(distanceSquaredFromDeferPx = 0, framesSinceDefer = 7))
    assert(Debugging.CherryVis.CherryVis.shouldRedefer(distanceSquaredFromDeferPx = 624, framesSinceDefer = 239))
    // walked out 25px or more: record now
    assert( ! Debugging.CherryVis.CherryVis.shouldRedefer(distanceSquaredFromDeferPx = 625, framesSinceDefer = 7))
    // cap reached: record anyway rather than vanish
    assert( ! Debugging.CherryVis.CherryVis.shouldRedefer(distanceSquaredFromDeferPx = 0, framesSinceDefer = 240))
  }
}
