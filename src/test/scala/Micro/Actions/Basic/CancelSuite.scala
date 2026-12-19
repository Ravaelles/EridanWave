package Micro.Actions.Basic

import org.scalatest.funsuite.AnyFunSuite

class CancelSuite extends AnyFunSuite {

  test("unattacked morphing non-bases finish, cheap or dying bases cancel") {
    // Owner order (BetaStar DT-less cancellations): past twenty percent
    // a morphing non-base keeps morphing whatever the plan switched to
    // or whatever shoots at it - the repeated build/cancel ping-pong
    // wastes the builder and the tech. Only cheap (<80%) or dying
    // (<=150 HP) bases cancel.
    assert(Cancel.progressPct(remainingFrames = 80, totalFrames = 100) == 20.0)
    assert(Cancel.progressPct(remainingFrames = 0, totalFrames = 100) == 100.0)
    assert(Cancel.keepMorphing(isTownHall = false, progressPct = 20.01, totalHp = 500))
    assert( ! Cancel.keepMorphing(isTownHall = false, progressPct = 20.0, totalHp = 500))
    assert( ! Cancel.keepMorphing(isTownHall = false, progressPct = 0.0, totalHp = 500))
    assert( ! Cancel.keepMorphing(isTownHall = true, progressPct = 79.9, totalHp = 750))
    assert( ! Cancel.keepMorphing(isTownHall = true, progressPct = 100.0, totalHp = 150))
    assert(Cancel.keepMorphing(isTownHall = true, progressPct = 80.0, totalHp = 750))
    assert(Cancel.keepMorphing(isTownHall = true, progressPct = 100.0, totalHp = 151))
  }

  test("one cancel execution per unit inside the guard window") {
    // Owner order (Steamhammer f722 churn): the same morphing
    // Gateway logged thousands of executions while its builder
    // restarted the warp - one execution per unit per guard
    // window, the order itself already spends the frame.
    assert(Cancel.recancelGuardFrames == 48)
    assert(Cancel.recancelAllowed(framesSinceLastExec = 48))
    assert(Cancel.recancelAllowed(framesSinceLastExec = 1000))
    assert( ! Cancel.recancelAllowed(framesSinceLastExec = 47))
    assert( ! Cancel.recancelAllowed(framesSinceLastExec = 0))
  }
}
