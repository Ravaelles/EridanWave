package Micro.Actions.Protoss

import org.scalatest.funsuite.AnyFunSuite

class BeScoutSuite extends AnyFunSuite {

  test("a scout under six shield points is shield-critical and must not trade volleys") {
    // Owner order 2026-12-23: below six shields the Scout stops
    // attacking (it exists to snipe carriers) and flees to ten tiles.
    assert(BeScout.criticalShields == 6)
    assert(BeScout.shieldCritical(shieldPoints = 0))
    assert(BeScout.shieldCritical(shieldPoints = 5))
    assert( ! BeScout.shieldCritical(shieldPoints = 6))
    assert( ! BeScout.shieldCritical(shieldPoints = 100))
    assert(BeScout.fleeRangeTiles == 10.0)
  }
}
