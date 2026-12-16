package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class FeedForwardSuite extends AnyFunSuite {

  test("regroup clears only past foe reach plus five tiles") {
    // Owner order: regroup (stop running, rebuild the line) only
    // when no enemy reaches any hull even with five spare tiles
    // of reach - inside the band the run continues.
    assert(FeedForward.guardBonusTiles == 5.0)
    assert(FeedForward.clearOfReach(nearestFoeTiles = 12.0, foeReachTiles = 6.0))
    assert( ! FeedForward.clearOfReach(nearestFoeTiles = 11.0, foeReachTiles = 6.0))
    assert( ! FeedForward.clearOfReach(nearestFoeTiles = 8.0, foeReachTiles = 4.0))
    assert(FeedForward.clearOfReach(nearestFoeTiles = 9.5, foeReachTiles = 4.0))
  }
}
