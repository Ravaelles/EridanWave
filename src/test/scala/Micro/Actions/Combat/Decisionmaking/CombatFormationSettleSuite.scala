package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class CombatFormationSettleSuite extends AnyFunSuite {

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
