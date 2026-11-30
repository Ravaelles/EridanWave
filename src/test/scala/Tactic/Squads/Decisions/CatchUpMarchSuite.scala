package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit
import bwapi.UnitType

class CatchUpMarchSuite extends AnyFunSuite {

  test("pins the catch-up trail") {
    assert(CatchUpMarch.behindMarginTiles == 5.0)
    assert(CatchUpMarch.behindEnterTiles == 6.0)
    assert(CatchUpMarch.behindExitTiles == 4.0)
  }

  test("a reinforcement five tiles back joins at full speed") {
    assert(CatchUpMarch.shouldCatchUp(behindTiles = 5.1))
    assert(CatchUpMarch.shouldCatchUp(behindTiles = 20.0))
    assert( ! CatchUpMarch.shouldCatchUp(behindTiles = 5.0))
    assert( ! CatchUpMarch.shouldCatchUp(behindTiles = 0.0))
    assert( ! CatchUpMarch.shouldCatchUp(behindTiles = -10.0))
  }

  test("the latch fires past six and releases inside four") {
    CatchUpMarch.reset()
    assert(CatchUpMarch.catchUp(1, behindTiles = 6.1))
    assert(CatchUpMarch.catchUp(1, behindTiles = 5.0))
    assert( ! CatchUpMarch.catchUp(1, behindTiles = 3.9))
    assert( ! CatchUpMarch.catchUp(1, behindTiles = 5.0))
  }

  test("a fresh unit only catches up past the sharp edge") {
    CatchUpMarch.reset()
    assert(CatchUpMarch.catchUp(7, behindTiles = 6.1))
    assert( ! CatchUpMarch.catchUp(8, behindTiles = 5.0))
  }

  test("the trail reads one anchor for march and duel alike") {
    TestKit.seedWorld()
    // MarchUnits and the rejoin leg feed the same pixel: unit gap minus
    // the alpha gap. No anchor, no trail - negative infinity never
    // clears the margin, exactly like the old inline math.
    val anchor = Some(Mathematics.Points.Pixel(320, 320))
    val me = TestKit.friendly(UnitType.Protoss_Zealot, 4242, 320, 320 + 8 * 32)
    assert(CatchUpMarch.behindAlphaTiles(me, anchor, alphaTiles = 3.0) == 5.0)
    assert(CatchUpMarch.behindAlphaTiles(me, anchor, alphaTiles = 8.0) == 0.0)
    assert(CatchUpMarch.behindAlphaTiles(me, None, alphaTiles = 3.0) == Double.NegativeInfinity)
  }
}
