package Debugging

import org.scalatest.funsuite.AnyFunSuite

class TempUnitLogSuite extends AnyFunSuite {

  test("only chain changes are logged") {
    assert(TempUnitLog.shouldLog(previous = "", chain = "0-Idle"))
    assert(TempUnitLog.shouldLog(previous = "0-Idle", chain = "0-Idle/3-Walk"))
    assert( ! TempUnitLog.shouldLog(previous = "0-Idle/3-Walk", chain = "0-Idle/3-Walk"))
  }
}
