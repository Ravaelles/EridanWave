package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class HealthyRepositionSuite extends AnyFunSuite {

  test("cooling scratched-but-healthy dragoons slide instead of yielding") {
    assert(HealthyReposition.slidesInsteadOfKiting(isDragoon = true, shieldWound = 18, totalHp = 66, cooldownLeft = 18))
    assert(HealthyReposition.slidesInsteadOfKiting(isDragoon = true, shieldWound = 40, totalHp = 120, cooldownLeft = 25))
  }

  test("fresher, dying, loaded or non-dragoon hulls keep the old legs") {
    assert( ! HealthyReposition.slidesInsteadOfKiting(isDragoon = true, shieldWound = 17, totalHp = 120, cooldownLeft = 25))
    assert( ! HealthyReposition.slidesInsteadOfKiting(isDragoon = true, shieldWound = 40, totalHp = 65, cooldownLeft = 25))
    assert( ! HealthyReposition.slidesInsteadOfKiting(isDragoon = true, shieldWound = 40, totalHp = 120, cooldownLeft = 17))
    assert( ! HealthyReposition.slidesInsteadOfKiting(isDragoon = false, shieldWound = 40, totalHp = 120, cooldownLeft = 25))
  }
}
