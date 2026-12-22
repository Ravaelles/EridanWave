package Micro.Actions.Combat.Maneuvering

import org.scalatest.funsuite.AnyFunSuite

class FacingAwaySuite extends AnyFunSuite {

  test("angle differences wrap through pi") {
    assert(Math.abs(FacingAway.angleDiff(foeAngle = 3.0, radiansFoeToUs = -3.0) - (2 * Math.PI - 6.0)) < 1e-9)
    assert(FacingAway.angleDiff(foeAngle = 0.0, radiansFoeToUs = 1.0) == 1.0)
  }

  test("facing means within seventy degrees, back means past three quarters of pi") {
    assert(FacingAway.facingUs(foeAngle = 0.0, radiansFoeToUs = FacingAway.facingHalfAngle))
    assert( ! FacingAway.facingUs(foeAngle = 0.0, radiansFoeToUs = FacingAway.facingHalfAngle + 0.01))
    assert(FacingAway.showingBack(foeAngle = 0.0, radiansFoeToUs = FacingAway.backAngle))
    assert(FacingAway.showingBack(foeAngle = 0.0, radiansFoeToUs = Math.PI))
    assert( ! FacingAway.showingBack(foeAngle = 0.0, radiansFoeToUs = FacingAway.backAngle - 0.01))
  }

  test("turned-away melee is dismissed, everything else is not") {
    assert(FacingAway.dismissMelee(isMelee = true, foeShowsBack = true))
    assert( ! FacingAway.dismissMelee(isMelee = true, foeShowsBack = false))
    assert( ! FacingAway.dismissMelee(isMelee = false, foeShowsBack = true))
  }
}
