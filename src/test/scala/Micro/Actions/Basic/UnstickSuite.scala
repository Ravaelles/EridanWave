package Micro.Actions.Basic

import org.scalatest.funsuite.AnyFunSuite

class UnstickSuite extends AnyFunSuite {

  test("a traveling hull keeps walking instead of donating a Hold flap") {
    // A hull failing to move with a far goal grinds into its own
    // clump - stopping it zeroes the failing counter and bills a
    // Hold flap, then the same wall eats the next 24 frames too.
    // Only arrived or attack-stuck hulls stop.
    assert(Unstick.arrivedTiles == 3.0)
    assert( ! Unstick.shouldStop(tryingToMove = true, finalDistPx = 3.0 * 32.0 + 1.0))
    assert(Unstick.shouldStop(tryingToMove = true, finalDistPx = 3.0 * 32.0))
    assert(Unstick.shouldStop(tryingToMove = false, finalDistPx = 100.0 * 32.0))
  }
}
