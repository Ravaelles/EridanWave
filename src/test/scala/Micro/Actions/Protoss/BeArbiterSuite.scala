package Micro.Actions.Protoss

import org.scalatest.funsuite.AnyFunSuite

class BeArbiterSuite extends AnyFunSuite {

  test("a near-whole-shield Arbiter holds the umbrella instead of retreating") {
    // Owner order 2026-12-26: shieldWound <= 4 never flees, however
    // entangled; past the floor the old entanglement line decides.
    assert(BeArbiter.shieldWoundRetreatMin == 4)
    assert(BeArbiter.retreatEntangledLine == -16)
    assert(BeArbiter.retreatApplies(shieldWound = 5, pixelsEntangled = 0))
    assert(BeArbiter.retreatApplies(shieldWound = 60, pixelsEntangled = -15))
    assert( ! BeArbiter.retreatApplies(shieldWound = 4, pixelsEntangled = 100))
    assert( ! BeArbiter.retreatApplies(shieldWound = 0, pixelsEntangled = 100))
    assert( ! BeArbiter.retreatApplies(shieldWound = 5, pixelsEntangled = -16))
    assert( ! BeArbiter.retreatApplies(shieldWound = 5, pixelsEntangled = -100))
  }

  test("junior arbiters spread eight tiles off seniors, retreat and casts outrank it (owner order 2026-12-27)") {
    assert(BeArbiter.spreadMinTiles == 8.0)
    // Detector-spread composition (already suite-pinned in
    // SeparationSuite): gate and destination compose at any
    // minimum, so the 8-tile spread arrives satisfied.
    assert(Mathematics.Separation.shouldSpread(usId = 5, olderId = 3, distTiles = 7.99, minTiles = BeArbiter.spreadMinTiles))
    assert( ! Mathematics.Separation.shouldSpread(usId = 5, olderId = 3, distTiles = 8.0, minTiles = BeArbiter.spreadMinTiles))
  }
}
