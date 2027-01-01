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

  test("retreat release holds the previous side inside the 8px band (owner order 2026-12-30)") {
    // Entry needs wound > 4 AND entangled > -16. Release needs
    // wound <= 4 OR entangled <= -24 (entry line - 8px). Between
    // -24 and -16 with wound > 4 neither fires nor releases:
    // the previous side holds instead of flapping as shield
    // regen and spacing forces oscillate both axes.
    assert(BeArbiter.retreatReleaseEntangledLine == BeArbiter.retreatEntangledLine - 8.0)
    // shield-whole releases at any entanglement
    assert(BeArbiter.retreatReleases(shieldWound = 4, pixelsEntangled = 100))
    assert(BeArbiter.retreatReleases(shieldWound = 0, pixelsEntangled = 100))
    // clearly clear of the ring releases despite the wound
    assert(BeArbiter.retreatReleases(shieldWound = 60, pixelsEntangled = -24))
    assert(BeArbiter.retreatReleases(shieldWound = 60, pixelsEntangled = -100))
    // inside the band: neither entry nor release (previous side holds)
    assert( ! BeArbiter.retreatReleases(shieldWound = 60, pixelsEntangled = -23))
    assert( ! BeArbiter.retreatReleases(shieldWound = 5, pixelsEntangled = -17))
    assert( ! BeArbiter.retreatApplies(shieldWound = 5, pixelsEntangled = -17))
    // just past the wound floor releases only via entanglement
    assert( ! BeArbiter.retreatReleases(shieldWound = 4.1, pixelsEntangled = 0))
    assert(BeArbiter.retreatApplies(shieldWound = 4.1, pixelsEntangled = 0))
  }

  test("arbiters never close inside the static-defense keep-out ring (owner order 2027-01-01)") {
    // Missile Turret / Photon Cannon / Spore Colony range is
    // seven tiles: the eye stations at 7.5 plus its wound
    // bonus (0..5 tiles via woundPercentBonus(0,5)) - the
    // Corsair spore-clearance shape applied to positioning.
    def inside(nearestStaticTiles: Double = 7.5, woundBonusTiles: Double = 0.0): Boolean =
      BeArbiter.insideStaticKeepOut(nearestStaticTiles, woundBonusTiles)
    assert(BeArbiter.staticKeepOutTiles == 7.5)
    assert(BeArbiter.staticKeepOutTilesFor(0.0) == 7.5)
    assert(BeArbiter.staticKeepOutTilesFor(5.0) == 12.5)
    assert( ! inside())
    assert(inside(nearestStaticTiles = 7.49))
    assert(inside(nearestStaticTiles = 0.0))
    assert(inside(nearestStaticTiles = 12.49, woundBonusTiles = 5.0))
    assert( ! inside(nearestStaticTiles = 12.5, woundBonusTiles = 5.0))
    assert( ! inside(nearestStaticTiles = Double.PositiveInfinity, woundBonusTiles = 5.0))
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
