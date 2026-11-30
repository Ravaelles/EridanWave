package Debugging.Visualizations

import bwapi.Color
import org.scalatest.funsuite.AnyFunSuite

/**
 * Combat-evaluation readout (owner order): the last per-hull verdict as
 * -10/+10% (confidence11 x 10, two decimals): green ahead, red behind,
 * yellow even, gray "--" with no enemy to read. Pinned here so the
 * trace contract never drifts from the verdict.
 */
class CombatEvalLabelSuite extends AnyFunSuite {

  test("confidence reads as percent strength, ten points per side") {
    assert(CombatEvalLabel.text(confidence11 = 1.0, hasFoe = true) == "+10.00%")
    assert(CombatEvalLabel.text(confidence11 = 0.5, hasFoe = true) == "+5.00%")
    assert(CombatEvalLabel.text(confidence11 = 0.0, hasFoe = true) == "+0.00%")
    assert(CombatEvalLabel.text(confidence11 = -1.0, hasFoe = true) == "-10.00%")
  }

  test("no enemy reads as gray dashes, never as confidence") {
    assert(CombatEvalLabel.text(confidence11 = 1.0, hasFoe = false) == "--")
    assert(CombatEvalLabel.color(confidence11 = 1.0, hasFoe = false) == Colors.DefaultGray)
  }

  test("green ahead, red behind, yellow even") {
    assert(CombatEvalLabel.color(confidence11 = 0.5, hasFoe = true) == Colors.NeonGreen)
    assert(CombatEvalLabel.color(confidence11 = -0.5, hasFoe = true) == Colors.NeonRed)
    assert(CombatEvalLabel.color(confidence11 = 0.0, hasFoe = true) == Colors.NeonYellow)
  }
}
