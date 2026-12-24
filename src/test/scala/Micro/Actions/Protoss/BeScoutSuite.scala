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

  test("the flee destination runs from the NEAREST foe, never the foe centroid") {
    // Review fix: direction used to come from the centroid of every
    // foe in matchups - a carrier north with marines south put the
    // centroid south of the Scout and the flee extended north,
    // toward the carrier. The nearest foe alone sets the ray, and
    // the destination lands ten edge tiles clear of it.
    val foe = Mathematics.Points.Pixel(0, 0)
    val own = Mathematics.Points.Pixel(320, 0)
    val dest = BeScout.fleeDest(nearestFoe = foe, own = own, nearestTiles = 5.0)
    assert(dest == Mathematics.Points.Pixel(480, 0))
    // foe due south of the hull: the flee runs due north, symmetric
    val destNorth = BeScout.fleeDest(nearestFoe = Mathematics.Points.Pixel(0, 0), own = Mathematics.Points.Pixel(0, 320), nearestTiles = 5.0)
    assert(destNorth == Mathematics.Points.Pixel(0, 480))
  }
}
