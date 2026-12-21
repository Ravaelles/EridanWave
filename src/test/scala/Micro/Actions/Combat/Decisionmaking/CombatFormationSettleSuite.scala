package Micro.Actions.Combat.Decisionmaking

import Mathematics.Points.Pixel
import Micro.Agency.DestinationStack
import org.scalatest.funsuite.AnyFunSuite

class CombatFormationSettleSuite extends AnyFunSuite {

  test("formation holds until actual contact, with no strength term") {
    assert(Combat.shouldSettleFormation(squadEngagedUpon = false))
    assert( ! Combat.shouldSettleFormation(squadEngagedUpon = true))
  }

  test("the engage slot freezes at first assignment and releases on contact") {
    val first = Pixel(320, 320)
    val moved = Pixel(640, 320)
    // entry: first live assignment freezes
    assert(DestinationStack.nextFrozenStation(Some(first), None, squadEngagedUpon = false) == (Some(first), Some(first)))
    // rebuild jumps do not move a frozen slot
    assert(DestinationStack.nextFrozenStation(Some(moved), Some(first), squadEngagedUpon = false) == (Some(first), Some(first)))
    // release: contact clears the freeze, live slot wins
    assert(DestinationStack.nextFrozenStation(Some(moved), Some(first), squadEngagedUpon = true) == (Some(moved), None))
    // a squad change drops the stale frozen slot
    assert(DestinationStack.nextFrozenStation(Some(moved), Some(first), squadEngagedUpon = false, sameSquad = false) == (Some(moved), Some(moved)))
    // no live slot clears the state
    assert(DestinationStack.nextFrozenStation(None, Some(first), squadEngagedUpon = false) == (None, None))
    assert(DestinationStack.nextFrozenStation(None, None, squadEngagedUpon = false) == (None, None))
  }

  test("a shields-spent dragoon kites only when enabled and unable to fire yet") {
    assert(Combat.woundedKiteMaxShields == 5)
    assert(Combat.woundedKiteMinCooldown == 7)
    assert(Combat.woundedDragoonKites(shields = 5, cooldownLeft = 7, enabled = true))
    assert(Combat.woundedDragoonKites(shields = 0, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 6, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 80, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 5, cooldownLeft = 6, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 0, cooldownLeft = 0, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 0, cooldownLeft = 40, enabled = false))
  }
}
