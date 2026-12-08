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

  test("a far straggler latches past eight and releases inside six") {
    // Owner order (ladder stragglers): the centroid only walks while
    // the anchor breathes with the fight, so a hull past eight tiles
    // from the pack joins at full speed whatever the anchor says -
    // and holds the frame until it is home instead of flapping back
    // to AdvanceGate every few frames.
    assert(CatchUpMarch.farCentroidEnterTiles == 8.0)
    assert(CatchUpMarch.farCentroidReleaseTiles == 6.0)
    CatchUpMarch.reset()
    assert(CatchUpMarch.catchUpFar(1, centroidTiles = 8.1))
    assert(CatchUpMarch.catchUpFar(1, centroidTiles = 7.0))
    assert( ! CatchUpMarch.catchUpFar(1, centroidTiles = 5.9))
    assert( ! CatchUpMarch.catchUpFar(1, centroidTiles = 7.0))
  }

  test("a fresh hull only catches far past the sharp edge") {
    CatchUpMarch.reset()
    assert(CatchUpMarch.catchUpFar(7, centroidTiles = 8.1))
    assert( ! CatchUpMarch.catchUpFar(8, centroidTiles = 8.0))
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
