package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.Close.CoolingSlideBehavior

class CoolingSlideBehaviorSuite extends AnyFunSuite {

  test("a fresh gun pushes in, a cooling one hangs back") {
    assert(CoolingSlideBehavior.urgency01(cooldownMax = 30, cooldownLeft = 0) == 1.0)
    assert(CoolingSlideBehavior.urgency01(cooldownMax = 30, cooldownLeft = 15) == 0.5)
    assert(CoolingSlideBehavior.urgency01(cooldownMax = 30, cooldownLeft = 30) == 0.0)
  }

  test("an overcooled gun never reverses the slide") {
    assert(CoolingSlideBehavior.urgency01(cooldownMax = 30, cooldownLeft = 45) == 0.0)
  }

  test("a domain the hull cannot shoot never NaNs the forces") {
    assert(CoolingSlideBehavior.urgency01(cooldownMax = 0, cooldownLeft = 0) == 1.0)
    assert( ! CoolingSlideBehavior.urgency01(cooldownMax = 0, cooldownLeft = 0).isNaN)
  }

  test("the terminal volleys loaded hittable guns instead of shuffling") {
    assert(CoolingSlideBehavior.shouldVolley(retreating = false, cooldownLeft = 0, hasHittable = true))
    assert( ! CoolingSlideBehavior.shouldVolley(retreating = true, cooldownLeft = 0, hasHittable = true))
    assert( ! CoolingSlideBehavior.shouldVolley(retreating = false, cooldownLeft = 8, hasHittable = true))
    assert( ! CoolingSlideBehavior.shouldVolley(retreating = false, cooldownLeft = 0, hasHittable = false))
  }
}
