package Micro.Actions.Combat.Decisionmaking

import Information.Battles.ArmyStrength
import org.scalatest.funsuite.AnyFunSuite

class PvZFightGateSuite extends AnyFunSuite {

  test("gate constants: under seven combat units, fire at 135, release at 145") {
    assert(PvZFightGate.combatUnitsLimit == 7)
    assert(PvZFightGate.latchEnterArmyStrengthUnits == 135.0)
    assert(PvZFightGate.latchExitArmyStrengthUnits == 145.0)
  }

  test("fires only in macro PvZ with a small army and weak mobile strength") {
    // the case: PvZ, six combat units, ASU at the threshold
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 6, armyStrengthUnits = 135.0) == ((true, false)))
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 0, armyStrengthUnits = 50.0) == ((true, false)))
    // seven combat units: the army is big enough to take fights
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 7, armyStrengthUnits = 100.0) == ((false, false)))
    // above the enter threshold: strength is fine, fight freely
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 3, armyStrengthUnits = 135.1) == ((false, false)))
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 3, armyStrengthUnits = 200.0) == ((false, true)))
  }

  test("never fires for non-Protoss armies") {
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = false, macroGame = true, combatUnits = 0, armyStrengthUnits = 0.0) == ((false, false)))
  }

  test("never fires outside macro PvZ") {
    assert(PvZFightGate.firesAndReleases(enemyZerg = false, ourProtoss = true, macroGame = true, combatUnits = 0, armyStrengthUnits = 0.0) == ((false, false)))
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = false, combatUnits = 0, armyStrengthUnits = 0.0) == ((false, false)))
  }

  test("releases at 145 alone, whatever the army grew to meanwhile") {
    // inside the hysteresis band neither fires nor releases: the
    // latch holds its side (Latch state machine, own suite)
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 20, armyStrengthUnits = 144.9) == ((false, false)))
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 6, armyStrengthUnits = 145.0) == ((false, true)))
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 20, armyStrengthUnits = 300.0) == ((false, true)))
  }

  test("an unscouted foe reads as infinity and never fires the gate") {
    assert(ArmyStrength.infinityScore == 9876.0)
    assert(PvZFightGate.firesAndReleases(enemyZerg = true, ourProtoss = true, macroGame = true, combatUnits = 0, armyStrengthUnits = ArmyStrength.infinityScore) == ((false, true)))
  }
}
