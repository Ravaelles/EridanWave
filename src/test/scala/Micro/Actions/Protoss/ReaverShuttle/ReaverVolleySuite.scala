package Micro.Actions.Protoss.ReaverShuttle

import org.scalatest.funsuite.AnyFunSuite

class ReaverVolleySuite extends AnyFunSuite {

  test("a loaded gun with a hittable non-static victim owns the frame") {
    // Owner order: always shoot when the enemy is in range and the
    // cooldown allows - walking the anchor or cooling the walk never
    // outranks a volley that is ready now. Statics keep their own
    // game (launch band, back-off), this is the open-field duel only.
    assert(ReaverVolley.mustShoot(scarabs = 1, hasActiveScarab = false, cooldownLeft = 0, hasHittableNonStatic = true))
    assert(ReaverVolley.mustShoot(scarabs = 5, hasActiveScarab = false, cooldownLeft = -3, hasHittableNonStatic = true))
    assert(!ReaverVolley.mustShoot(scarabs = 0, hasActiveScarab = false, cooldownLeft = 0, hasHittableNonStatic = true))
    assert(!ReaverVolley.mustShoot(scarabs = 1, hasActiveScarab = true, cooldownLeft = 0, hasHittableNonStatic = true))
    assert(!ReaverVolley.mustShoot(scarabs = 1, hasActiveScarab = false, cooldownLeft = 8, hasHittableNonStatic = true))
    assert(!ReaverVolley.mustShoot(scarabs = 1, hasActiveScarab = false, cooldownLeft = 0, hasHittableNonStatic = false))
  }
}
