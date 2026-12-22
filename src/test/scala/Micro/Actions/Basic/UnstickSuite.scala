package Micro.Actions.Basic

import org.scalatest.funsuite.AnyFunSuite

class UnstickSuite extends AnyFunSuite {

  test("unstick fires only on a genuinely wedged hull: stuck and still") {
    assert(Unstick.wedgeWindowFrames == 9)
    // stuck detector quiet: never
    assert( ! Unstick.isWedged(seeminglyStuck = false, movedRecently = false))
    assert( ! Unstick.isWedged(seeminglyStuck = false, movedRecently = true))
    // stuck and still for the whole window: wedged, stop applies
    assert(Unstick.isWedged(seeminglyStuck = true, movedRecently = false))
    // stuck by the attack counter while maneuvering (position changed
    // inside the window): NOT wedged - the stop would only interrupt
    // the maneuver (owner order 2026-12-22)
    assert( ! Unstick.isWedged(seeminglyStuck = true, movedRecently = true))
  }
}
