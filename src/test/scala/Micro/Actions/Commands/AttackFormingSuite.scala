package Micro.Actions.Commands

import org.scalatest.funsuite.AnyFunSuite

class AttackFormingSuite extends AnyFunSuite {

  test("no Attack walks out of a forming line without something hittable") {
    // Owner order (15Drag_v_16Drag): while the squad drills or holds
    // formed, a hull with nothing hittable never walks a far
    // designation out - the feet stay with the line instead of trading
    // the concave. Hulls with something hittable keep their duel
    // outright; lone hulls keep theirs (nothing to form with).
    assert(Attack.holdsForForming(isForming = true, isLone = false, hasHittable = false))
    assert( ! Attack.holdsForForming(isForming = true, isLone = false, hasHittable = true))
    assert( ! Attack.holdsForForming(isForming = true, isLone = true, hasHittable = false))
    assert( ! Attack.holdsForForming(isForming = false, isLone = false, hasHittable = false))
  }
}
