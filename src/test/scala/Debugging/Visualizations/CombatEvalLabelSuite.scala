package Debugging.Visualizations

import bwapi.Text
import org.scalatest.funsuite.AnyFunSuite

/**
 * Combat-evaluation readout (owner order): the local strength ratio
 * as a signed integer percent over parity (1.0 even): green ahead,
 * red behind, yellow even, gray "--" with no enemy to read.
 */
class CombatEvalLabelSuite extends AnyFunSuite {

  test("the ratio reads as signed percent over parity") {
    assert(CombatEvalLabel.text(combatEval = 1.35, hasFoe = true) == "+35%")
    assert(CombatEvalLabel.text(combatEval = 1.0, hasFoe = true) == "+0%")
    assert(CombatEvalLabel.text(combatEval = 0.8, hasFoe = true) == "-20%")
    assert(CombatEvalLabel.text(combatEval = 0.996, hasFoe = true) == "+0%")
    assert(CombatEvalLabel.text(combatEval = 1.004, hasFoe = true) == "+0%")
  }

  test("no enemy reads as gray dashes") {
    assert(CombatEvalLabel.text(combatEval = 2.0, hasFoe = false) == "--")
    assert(CombatEvalLabel.color(combatEval = 2.0, hasFoe = false) == Text.Grey)
  }

  test("green ahead, red behind, yellow even") {
    assert(CombatEvalLabel.color(combatEval = 1.5, hasFoe = true) == Text.Green)
    assert(CombatEvalLabel.color(combatEval = 0.5, hasFoe = true) == Text.Red)
    assert(CombatEvalLabel.color(combatEval = 1.0, hasFoe = true) == Text.Yellow)
    // color follows the rounded text: +0%/-0% near parity read yellow
    assert(CombatEvalLabel.color(combatEval = 1.004, hasFoe = true) == Text.Yellow)
    assert(CombatEvalLabel.color(combatEval = 0.996, hasFoe = true) == Text.Yellow)
  }
}
