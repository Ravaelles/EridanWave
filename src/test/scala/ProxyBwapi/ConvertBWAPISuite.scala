package ProxyBwapi

import org.scalatest.funsuite.AnyFunSuite

// Adapted port from f/dropped-messy-2026: this tree's ConvertBWAPI
// adds +pi/2 (ancestor PurpleWave semantics - every facing reader
// in the tree is built on it), where the old branch subtracted.
class ConvertBWAPISuite extends AnyFunSuite {

  private val eps = 1e-9

  test("bwapi north (0) reads as pi/2 in this tree's convention") {
    assert(math.abs(ConvertBWAPI.angle(0.0) - Math.PI / 2) < eps)
  }

  test("bwapi east (pi/2) reads as pi") {
    assert(math.abs(ConvertBWAPI.angle(Math.PI / 2) - Math.PI) < eps)
  }

  test("bwapi south (pi) reads as 3pi/2") {
    assert(math.abs(ConvertBWAPI.angle(Math.PI) - 3 * Math.PI / 2) < eps)
  }

  test("bwapi west (3pi/2) reads as 2pi (normalize keeps the endpoint)") {
    assert(math.abs(ConvertBWAPI.angle(3 * Math.PI / 2) - 2 * Math.PI) < eps)
  }
}
