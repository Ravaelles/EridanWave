package Debugging

import org.scalatest.funsuite.AnyFunSuite

class UnitBehaviorLogSuite extends AnyFunSuite {

  test("the focus unit is the oldest land dragoon, else the oldest land warrior") {
    // Owner order (UMS focus log): one hull per game, dragoon first -
    // the file follows the same hull from the first frame, so order
    // flaps read as alternations instead of noise.
    assert(UnitBehaviorLog.pickFocus(Seq((7, true), (3, false))) == Some(7))
    assert(UnitBehaviorLog.pickFocus(Seq((9, false), (3, false))) == Some(3))
    assert(UnitBehaviorLog.pickFocus(Seq.empty) == None)
  }

  test("manual behavior.txt ids pin the focus hull, wildcard and strangers do not") {
    // The documented operator control: ids armed in behavior.txt win
    // over the auto-pick (smallest eligible armed hull, deterministic);
    // "*" arms every hull for BehaviorLog but pins no single focus, and
    // an armed id that is not an eligible warrior picks nothing.
    assert(UnitBehaviorLog.pickManualFocus(Seq(30, 74, 12), Set("74")) == Some(74))
    assert(UnitBehaviorLog.pickManualFocus(Seq(30, 74, 12), Set("74", "30")) == Some(30))
    assert(UnitBehaviorLog.pickManualFocus(Seq(30, 74), Set("*")) == None)
    assert(UnitBehaviorLog.pickManualFocus(Seq(30, 74), Set("999")) == None)
    assert(UnitBehaviorLog.pickManualFocus(Seq.empty, Set("74")) == None)
    assert(UnitBehaviorLog.pickManualFocus(Seq(30, 74), Set.empty) == None)
  }

  test("the focus row carries frame, unit and chain for the batch rollup") {
    assert(UnitBehaviorLog.format(frame = 89, unitId = 74, chain = "Kite/KiteAway") == "89 74 Kite/KiteAway")
  }
}
