package Macro.Gathering

import org.scalatest.funsuite.AnyFunSuite

class GatheringSuite extends AnyFunSuite {

  test("gas pump worker cap is five (owner order 2026-12-29)") {
    assert(Gathering.maxGasWorkersPerPump == 5)
    // room below the cap, none at or above it
    assert(Gathering.gasPumpHasRoom(0))
    assert(Gathering.gasPumpHasRoom(3))
    assert(Gathering.gasPumpHasRoom(4))
    assert( ! Gathering.gasPumpHasRoom(5))
    assert( ! Gathering.gasPumpHasRoom(6))
    assert( ! Gathering.gasPumpHasRoom(20))
  }
}
