package Gameplans.Protoss.PvZ

import Gameplans.Protoss.PvZ.policy.WeakArmyDefense
import org.scalatest.funsuite.AnyFunSuite

class WeakArmyDefenseSuite extends AnyFunSuite {

  test("a weak PvZ handful holds home instead of attacking") {
    // Owner order: below 160 backbone skim with at most fifteen
    // warriors and two Dragoons the army defends - marching out
    // donates the handful.
    assert(WeakArmyDefense.weakArmyUnits == 160.0)
    assert(WeakArmyDefense.weakCombatUnits == 15)
    assert(WeakArmyDefense.weakDragoons == 2)
    assert(WeakArmyDefense.holdHome(armyUnits = 0.0, combatUnits = 0, dragoons = 0))
    assert(WeakArmyDefense.holdHome(armyUnits = 159.9, combatUnits = 15, dragoons = 2))
    assert( ! WeakArmyDefense.holdHome(armyUnits = 160.0, combatUnits = 15, dragoons = 2))
    assert( ! WeakArmyDefense.holdHome(armyUnits = 0.0, combatUnits = 16, dragoons = 2))
    assert( ! WeakArmyDefense.holdHome(armyUnits = 0.0, combatUnits = 15, dragoons = 3))
    assert( ! WeakArmyDefense.holdHome(armyUnits = 500.0, combatUnits = 40, dragoons = 12))
  }
}
