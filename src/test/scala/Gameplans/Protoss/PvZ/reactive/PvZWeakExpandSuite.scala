package Gameplans.Protoss.PvZ.reactive

import org.scalatest.funsuite.AnyFunSuite

class PvZWeakExpandSuite extends AnyFunSuite {

  test("a weak sub-four-base army expands instead of grinding") {
    // Owner order (Crona grind): sitting on two bases past 120 supply
    // with an army at 130 or less while failing to kill the Zerg trades
    // the game away - take bases up to four and hold the middle instead
    // of attacking a fortified base forever.
    assert(PvZWeakExpand.shouldExpand(supplyUsed = 120, miningBases = 2, armyTotal = 130.0))
    assert(PvZWeakExpand.shouldExpand(supplyUsed = 200, miningBases = 3, armyTotal = 50.0))
    assert( ! PvZWeakExpand.shouldExpand(supplyUsed = 119, miningBases = 2, armyTotal = 130.0))
    assert( ! PvZWeakExpand.shouldExpand(supplyUsed = 120, miningBases = 4, armyTotal = 130.0))
    assert( ! PvZWeakExpand.shouldExpand(supplyUsed = 120, miningBases = 2, armyTotal = 130.1))
  }
}
