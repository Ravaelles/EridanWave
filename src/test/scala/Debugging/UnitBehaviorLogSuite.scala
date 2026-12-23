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

  test("the focus row carries frame, unit and chain for the batch rollup") {
    assert(UnitBehaviorLog.format(frame = 89, unitId = 74, chain = "Kite/KiteAway") == "89 74 Kite/KiteAway")
  }
}
