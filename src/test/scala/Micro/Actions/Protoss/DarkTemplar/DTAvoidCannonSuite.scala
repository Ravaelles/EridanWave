package Micro.Actions.Protoss.DarkTemplar

import org.scalatest.funsuite.AnyFunSuite

class DTAvoidCannonSuite extends AnyFunSuite {

  test("the keep-out edge is 7.3 tiles, release past eight") {
    // Owner order (BetaStar double loss): remembered completed
    // cannons keep the blade outside 7.3 edge-to-edge - the same
    // keep-out the army holds - latched until past eight.
    assert(DTAvoidCannon.keepOutTiles == 7.3)
    assert(DTAvoidCannon.releaseTiles == 8.0)
    assert(DTAvoidCannon.insideKeepOut(7.29))
    assert(DTAvoidCannon.insideKeepOut(0.0))
    assert( ! DTAvoidCannon.insideKeepOut(7.3))
    assert( ! DTAvoidCannon.insideKeepOut(12.0))
  }

  test("the latch enters sharp at the edge and releases past eight") {
    DTAvoidCannon.reset()
    assert(DTAvoidCannon.avoidLatched(1, 7.29))
    assert(DTAvoidCannon.avoidLatched(1, 7.8))
    assert( ! DTAvoidCannon.avoidLatched(1, 8.01))
    assert( ! DTAvoidCannon.avoidLatched(2, 7.8))
    assert(DTAvoidCannon.avoidLatched(2, 5.0))
  }
}
