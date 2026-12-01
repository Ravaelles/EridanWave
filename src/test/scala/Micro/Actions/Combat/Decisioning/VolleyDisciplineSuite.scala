package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyDiscipline}

class VolleyDisciplineSuite extends AnyFunSuite {

  test("loaded hittable volleys own the frame") {
    assert(VolleyDiscipline.shouldVolley(retreating = false, cooldownLeft = 0, hasHittable = true))
    assert(VolleyDiscipline.shouldVolley(retreating = false, cooldownLeft = -3, hasHittable = true))
  }

  test("cooling guns, empty reach and retreating hulls never hold the volley") {
    assert( ! VolleyDiscipline.shouldVolley(retreating = false, cooldownLeft = 5, hasHittable = true))
    assert( ! VolleyDiscipline.shouldVolley(retreating = false, cooldownLeft = 0, hasHittable = false))
    assert( ! VolleyDiscipline.shouldVolley(retreating = true, cooldownLeft = 0, hasHittable = true))
  }

  test("volleys plant only truly in range, past the epsilon") {
    assert(VolleyDiscipline.geometricallyInRange(distPixels = 100.0, rangePixels = 128.0))
    assert( ! VolleyDiscipline.geometricallyInRange(distPixels = 127.0, rangePixels = 128.0))
    assert( ! VolleyDiscipline.geometricallyInRange(distPixels = 128.0, rangePixels = 128.0))
    assert( ! VolleyDiscipline.geometricallyInRange(distPixels = 200.0, rangePixels = 128.0))
  }
}
