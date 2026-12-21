package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class CombatFormationSettleSuite extends AnyFunSuite {

  test("weaker than 280 percent locally settles before contact") {
    assert(Combat.formationSettleCombatEvalMax == 2.8)
    assert(Combat.shouldSettleFormation(combatEval = 0.5, squadEngagedUpon = false))
    assert(Combat.shouldSettleFormation(combatEval = 1.0, squadEngagedUpon = false))
    assert(Combat.shouldSettleFormation(combatEval = 2.0, squadEngagedUpon = false))
    assert(Combat.shouldSettleFormation(combatEval = 2.79, squadEngagedUpon = false))
    assert( ! Combat.shouldSettleFormation(combatEval = 2.8, squadEngagedUpon = false))
    assert( ! Combat.shouldSettleFormation(combatEval = 3.5, squadEngagedUpon = false))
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

  test("contact releases the hold absolutely, whatever the local ratio") {
    assert( ! Combat.shouldSettleFormation(combatEval = 0.2, squadEngagedUpon = true))
    assert( ! Combat.shouldSettleFormation(combatEval = 1.0, squadEngagedUpon = true))
    assert( ! Combat.shouldSettleFormation(combatEval = 2.5, squadEngagedUpon = true))
  }
}
