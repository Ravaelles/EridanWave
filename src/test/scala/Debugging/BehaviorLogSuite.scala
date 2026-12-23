package Debugging

import org.scalatest.funsuite.AnyFunSuite

class BehaviorLogSuite extends AnyFunSuite {

  test("arm file lines trim and drop blanks, ids and the wildcard survive") {
    assert(BehaviorLog.parseArmed(Seq("74", " 207 ", "", "   ", "*")) == Set("74", "207", "*"))
    assert(BehaviorLog.parseArmed(Seq.empty).isEmpty)
    assert(BehaviorLog.parseArmed(Seq("", "  ")).isEmpty)
  }
}
