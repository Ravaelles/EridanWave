package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class PvZFightGateSuite extends AnyFunSuite {

  test("gate constants: under seven combat units, latch at 135, release at 145") {
    assert(PvZFightGate.combatUnitsLimit == 7)
    assert(PvZFightGate.latchEnterArmyStrengthUnits == 135.0)
    assert(PvZFightGate.latchExitArmyStrengthUnits == 145.0)
  }

  test("latch enters only in macro PvZ with a small army and weak mobile strength") {
    // the case: PvZ, six combat units, ASU at the threshold
    assert(PvZFightGate.nextLatched(latchet = false, enemyZerg = true, macroGame = true, combatUnits = 6, armyStrengthUnits = 135.0))
    assert(PvZFightGate.nextLatched(latchet = false, enemyZerg = true, macroGame = true, combatUnits = 0, armyStrengthUnits = 50.0))
    // seven combat units: the army is big enough to take fights
    assert( ! PvZFightGate.nextLatched(latchet = false, enemyZerg = true, macroGame = true, combatUnits = 7, armyStrengthUnits = 100.0))
    // above the enter threshold: strength is fine, fight freely
    assert( ! PvZFightGate.nextLatched(latchet = false, enemyZerg = true, macroGame = true, combatUnits = 3, armyStrengthUnits = 135.1))
    assert( ! PvZFightGate.nextLatched(latchet = false, enemyZerg = true, macroGame = true, combatUnits = 3, armyStrengthUnits = 200.0))
  }

  test("latch never enters outside macro PvZ") {
    assert( ! PvZFightGate.nextLatched(latchet = false, enemyZerg = false, macroGame = true, combatUnits = 0, armyStrengthUnits = 0.0))
    assert( ! PvZFightGate.nextLatched(latchet = false, enemyZerg = true, macroGame = false, combatUnits = 0, armyStrengthUnits = 0.0))
  }

  test("latch releases only at 145, whatever the army grows to meanwhile") {
    // still latched inside the hysteresis band, even at 20 combat units
    assert(PvZFightGate.nextLatched(latchet = true, enemyZerg = true, macroGame = true, combatUnits = 20, armyStrengthUnits = 144.9))
    assert(PvZFightGate.nextLatched(latchet = true, enemyZerg = true, macroGame = true, combatUnits = 6, armyStrengthUnits = 135.0))
    // release at exactly 145
    assert( ! PvZFightGate.nextLatched(latchet = true, enemyZerg = true, macroGame = true, combatUnits = 6, armyStrengthUnits = 145.0))
    assert( ! PvZFightGate.nextLatched(latchet = true, enemyZerg = true, macroGame = true, combatUnits = 20, armyStrengthUnits = 300.0))
  }
}
