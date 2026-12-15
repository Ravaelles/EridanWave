package Micro.Actions.Basic

import org.scalatest.funsuite.AnyFunSuite

class CancelSuite extends AnyFunSuite {

  test("unattacked non-base morphs finish, everything else keeps today's cancel") {
    // Owner order (BetaStar DT-less cancellations): a plan switch
    // cancels the request side, never an unattacked non-base hull
    // already morphing - no more build/cancel ping-pong on tech the
    // enemy never shows an answer for.
    assert(Cancel.finishesUntouched(isTownHall = false, unpowered = false, damaged = false))
    assert( ! Cancel.finishesUntouched(isTownHall = true, unpowered = false, damaged = false))
    assert( ! Cancel.finishesUntouched(isTownHall = false, unpowered = true, damaged = false))
    assert( ! Cancel.finishesUntouched(isTownHall = false, unpowered = false, damaged = true))
    assert( ! Cancel.finishesUntouched(isTownHall = true, unpowered = true, damaged = true))
  }
}
