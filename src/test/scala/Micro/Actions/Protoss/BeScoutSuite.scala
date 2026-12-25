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

  test("critical is latched: partial regen past six does not rejoin the fight") {
    // Review fix 2026-12-25: the stateless gate released at >= 6
    // shields - seconds after breaking contact - and Dogfight sent
    // the wounded hull straight back at the carrier. Entry stays
    // under six; release needs thirty shields (rule 10 hysteresis).
    assert(BeScout.recoverShields == 30)
    assert(BeScout.shieldRecovered(shieldPoints = 30))
    assert(BeScout.shieldRecovered(shieldPoints = 60))
    assert( ! BeScout.shieldRecovered(shieldPoints = 29))
    assert( ! BeScout.shieldRecovered(shieldPoints = 6))
    BeScout.reset()
    assert(BeScout.criticalLatched(unitId = 901, shieldPoints = 5))
    assert(BeScout.criticalLatched(unitId = 901, shieldPoints = 6))
    assert(BeScout.criticalLatched(unitId = 901, shieldPoints = 20))
    assert(BeScout.criticalLatched(unitId = 901, shieldPoints = 29))
    assert( ! BeScout.criticalLatched(unitId = 901, shieldPoints = 30))
    assert( ! BeScout.criticalLatched(unitId = 901, shieldPoints = 20))
    // a fresh hull at partial shields was never critical
    assert( ! BeScout.criticalLatched(unitId = 902, shieldPoints = 20))
    BeScout.reset()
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
