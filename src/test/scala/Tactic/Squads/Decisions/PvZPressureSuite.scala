package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class PvZPressureSuite extends AnyFunSuite {

  test("a real PvZ army votes Fight whatever the sims say") {
    // Owner order: at 160+ army-strength units with twenty plus
    // combat units the posture is Fight - the army walks out
    // instead of posing while the Zerg techs. Both bars are
    // floors: either one missing and the sims keep their say.
    assert(PvZPressure.armyUnitsBar == 160.0)
    assert(PvZPressure.combatUnitsBar == 20)
    assert(PvZPressure.shouldForceFight(vsZerg = true, armyUnits = 160.0, combatUnits = 20))
    assert(PvZPressure.shouldForceFight(vsZerg = true, armyUnits = 300.0, combatUnits = 40))
    assert( ! PvZPressure.shouldForceFight(vsZerg = true, armyUnits = 159.9, combatUnits = 40))
    assert( ! PvZPressure.shouldForceFight(vsZerg = true, armyUnits = 300.0, combatUnits = 19))
    assert( ! PvZPressure.shouldForceFight(vsZerg = false, armyUnits = 300.0, combatUnits = 40))
  }
}
