package Micro.Actions.Combat.Maneuvering

import org.scalatest.funsuite.AnyFunSuite

class AvoidLurkersSuite extends AnyFunSuite {

  test("scarabs let a Reaver close Lurkers, everything else dodges wide") {
    assert(AvoidLurkers.avoidTilesFor(isReaver = true, scarabs = 1) == 7.05)
    assert(AvoidLurkers.avoidTilesFor(isReaver = true, scarabs = 5) == 7.05)
    assert(AvoidLurkers.avoidTilesFor(isReaver = true, scarabs = 0) == 9.5)
    assert(AvoidLurkers.avoidTilesFor(isReaver = false, scarabs = 5) == 9.5)
    assert(AvoidLurkers.avoidTilesFor(isReaver = false, scarabs = 0) == 9.5)
    assert(AvoidLurkers.avoidTiles == 9.5)
    assert(AvoidLurkers.fleeTiles == 10.0)
  }

  test("a maxed Protoss hull with shields whole does not dodge lurkers (owner order 2027-01-01)") {
    // At 190+ supply the army trades through the field instead
    // of milling at its edge - but only while this hull's own
    // shields are (nearly) whole: shieldWound past eighteen
    // keeps the dodge. Non-Protoss never stands down.
    def stands(isProtoss: Boolean = true, supplyUsed200: Int = 190, shieldWound: Int = 18): Boolean =
      AvoidLurkers.maxedArmyStandDownApplies(isProtoss, supplyUsed200, shieldWound)
    assert(AvoidLurkers.maxedSupplyUsed == 190)
    assert(AvoidLurkers.maxedShieldWoundMax == 18)
    assert(stands())
    assert(stands(supplyUsed200 = 200, shieldWound = 0))
    assert( ! stands(supplyUsed200 = 189))
    assert( ! stands(shieldWound = 19))
    assert( ! stands(isProtoss = false))
  }

  test("a field of burrowed lurkers is dodged even when visible; the dodge latches past the band (owner order 2026-12-29)") {
    // Trace f15971-16015: zealots Push/Chase-flapped across a many-
    // lurker field (Avoid fired only on unseen-memory frames).
    assert(AvoidLurkers.lurkerFieldMinCount == 2)
    assert(AvoidLurkers.lurkerFieldApplies(2))
    assert(AvoidLurkers.lurkerFieldApplies(6))
    assert( ! AvoidLurkers.lurkerFieldApplies(1))
    assert( ! AvoidLurkers.lurkerFieldApplies(0))
    // Release: nearest lurker (seen or remembered) past band + margin.
    assert(AvoidLurkers.releaseMarginTiles == 2.0)
    assert( ! AvoidLurkers.lurkerReleased(nearestTiles = 11.5, bandTiles = 9.5))
    assert(AvoidLurkers.lurkerReleased(nearestTiles = 11.6, bandTiles = 9.5))
    assert( ! AvoidLurkers.lurkerReleased(nearestTiles = 9.0, bandTiles = 9.5))
    assert(AvoidLurkers.lurkerReleased(nearestTiles = Double.PositiveInfinity, bandTiles = 9.5))
  }
}
