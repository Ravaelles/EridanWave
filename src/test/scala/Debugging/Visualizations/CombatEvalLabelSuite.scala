package Debugging.Visualizations

import bwapi.Text
import org.scalatest.funsuite.AnyFunSuite

/**
 * Combat-evaluation readout (owner order): the last per-hull verdict as
 * an integer (-10/+10, confidence11 x 10 rounded, no decimals): green
 * ahead, red behind, yellow even, gray "--" with no enemy to read. Font
 * carries the color on no background. Pinned here so the trace contract
 * never drifts from the verdict.
 */
class CombatEvalLabelSuite extends AnyFunSuite {

  test("confidence reads as an integer, ten points per side") {
    assert(CombatEvalLabel.text(confidence11 = 1.0, hasFoe = true) == "+10%")
    assert(CombatEvalLabel.text(confidence11 = 0.5, hasFoe = true) == "+5%")
    assert(CombatEvalLabel.text(confidence11 = 0.0, hasFoe = true) == "+0%")
    assert(CombatEvalLabel.text(confidence11 = -1.0, hasFoe = true) == "-10%")
    assert(CombatEvalLabel.text(confidence11 = 0.94, hasFoe = true) == "+9%")
    assert(CombatEvalLabel.text(confidence11 = -0.06, hasFoe = true) == "-1%")
  }

  test("no enemy reads as gray dashes, never as confidence") {
    assert(CombatEvalLabel.text(confidence11 = 1.0, hasFoe = false) == "--")
    assert(CombatEvalLabel.color(confidence11 = 1.0, hasFoe = false) == Text.Grey)
  }

  test("green ahead, red behind, yellow even, gray with no foe") {
    assert(CombatEvalLabel.color(confidence11 = 0.5, hasFoe = true) == Text.Green)
    assert(CombatEvalLabel.color(confidence11 = -0.5, hasFoe = true) == Text.Red)
    assert(CombatEvalLabel.color(confidence11 = 0.0, hasFoe = true) == Text.Yellow)
  }
}
