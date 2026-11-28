package Micro.Actions.Commands

import Micro.Actions.Combat.Tactics.Spot
import Micro.Actions.Combat.Tactics.Potshots.Bust
import org.scalatest.funsuite.AnyFunSuite

/**
 * Order-issuing leaves claim their frames (code review): a container
 * reports through its leaves and never under its own name, so an
 * action that issues BWAPI orders directly must NOT be a container -
 * otherwise the wrapper withholds its name and the frame stays silent.
 * Travel/Attack/Bust/Spot all issue moves/attacks/holds outright.
 */
class OrderIssuingLeavesSuite extends AnyFunSuite {

  test("order-issuing leaves are not containers") {
    assert( ! Travel.isContainer)
    assert( ! Attack.isContainer)
    assert( ! Bust.isContainer)
    assert( ! Spot.isContainer)
  }
}
