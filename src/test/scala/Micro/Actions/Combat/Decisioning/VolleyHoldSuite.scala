package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold}

class VolleyHoldSuite extends AnyFunSuite {

  test("loaded hittable volleys own the frame") {
    assert(VolleyHold.shouldVolley(retreating = false, cooldownLeft = 0, hasHittable = true))
    assert(VolleyHold.shouldVolley(retreating = false, cooldownLeft = -3, hasHittable = true))
  }

  test("cooling guns, empty reach and retreating hulls never hold the volley") {
    assert( ! VolleyHold.shouldVolley(retreating = false, cooldownLeft = 5, hasHittable = true))
    assert( ! VolleyHold.shouldVolley(retreating = false, cooldownLeft = 0, hasHittable = false))
    assert( ! VolleyHold.shouldVolley(retreating = true, cooldownLeft = 0, hasHittable = true))
  }

  test("volleys plant only truly in range, past the epsilon") {
    assert(VolleyHold.geometricallyInRange(distPixels = 100.0, rangePixels = 128.0))
    assert( ! VolleyHold.geometricallyInRange(distPixels = 127.0, rangePixels = 128.0))
    assert( ! VolleyHold.geometricallyInRange(distPixels = 128.0, rangePixels = 128.0))
    assert( ! VolleyHold.geometricallyInRange(distPixels = 200.0, rangePixels = 128.0))
  }
}
