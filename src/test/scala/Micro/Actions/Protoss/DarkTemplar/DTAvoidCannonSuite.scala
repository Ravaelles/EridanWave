package Micro.Actions.Protoss.DarkTemplar

import org.scalatest.funsuite.AnyFunSuite

class DTAvoidCannonSuite extends AnyFunSuite {

  test("the keep-out edge is 7.5 tiles, release past eight") {
    // Owner order (BetaStar double loss, f9805 series): remembered
    // completed cannons keep the blade outside the edge - the
    // army 7.3 floor plus 0.2, after blades kept breathing in
    // and out of the 7.3 edge on march momentum - latched until
    // past eight.
    assert(DTAvoidCannon.keepOutTiles == 7.5)
    assert(DTAvoidCannon.releaseTiles == 8.0)
    assert(DTAvoidCannon.insideKeepOut(7.49))
    assert(DTAvoidCannon.insideKeepOut(0.0))
    assert( ! DTAvoidCannon.insideKeepOut(7.5))
    assert( ! DTAvoidCannon.insideKeepOut(12.0))
  }

  test("rooted at the ring, the blade eases a tenth tile out") {
    // Owner order: latched and unchanged for two frames, the
    // blade steps back 0.1 tiles instead of breathing on the
    // edge while the hunt recommits it inward.
    assert(DTAvoidCannon.stillStepTiles == 0.1)
    assert(DTAvoidCannon.stillFrames == 2)
    assert(DTAvoidCannon.stillEnough(0.0))
    assert( ! DTAvoidCannon.stillEnough(0.01))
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
