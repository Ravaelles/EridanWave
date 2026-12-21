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

  test("contact releases the hold absolutely, whatever the local ratio") {
    assert( ! Combat.shouldSettleFormation(combatEval = 0.2, squadEngagedUpon = true))
    assert( ! Combat.shouldSettleFormation(combatEval = 1.0, squadEngagedUpon = true))
    assert( ! Combat.shouldSettleFormation(combatEval = 2.5, squadEngagedUpon = true))
  }
}
