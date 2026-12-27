package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

// Adapted port from f/dropped-messy-2026: this tree's rule counts
// combat presence within eight tiles (boolean), not in-range
// alternatives.
class OverlordSnipeSuite extends AnyFunSuite {

  test("a lone Overlord in range with no combat near is sniped") {
    assert(OverlordSnipe.allowed(overlordInRange = true, combatNear = false))
  }

  test("an out-of-range Overlord is never chased") {
    assert( ! OverlordSnipe.allowed(overlordInRange = false, combatNear = false))
    assert( ! OverlordSnipe.allowed(overlordInRange = false, combatNear = true))
  }

  test("combat presence inside eight tiles outranks the Overlord") {
    assert( ! OverlordSnipe.allowed(overlordInRange = true, combatNear = true))
  }

  test("suppressor radius is eight tiles, boundary inclusive") {
    assert(OverlordSnipe.combatNearTiles == 8.0)
    assert(OverlordSnipe.withinSuppressorTiles(8.0 * 32.0))
    assert( ! OverlordSnipe.withinSuppressorTiles(8.0 * 32.0 + 1.0))
  }
}
