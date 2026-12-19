package Debugging.Visualizations

import bwapi.Text

/**
 * Combat-evaluation readout (owner order, ported from f/step-a where
 * the label reads confidence11): here it renders the local strength
 * ratio `unit.combatEval()` (1.0 parity, 1.5 at +50%) as a signed
 * percent - green ahead, red behind, yellow even, gray "--" with no
 * enemy to read. Display only on this branch: no decision reads the
 * ratio yet (on f/step-a retreat/march gates consume it). No
 * background box.
 */
object CombatEvalLabel {

  /** Signed percent advantage over parity, rounded to an integer. */
  def percent(combatEval: Double): Double =
    (combatEval - 1.0) * 100.0

  def text(combatEval: Double, hasFoe: Boolean): String =
    if ( ! hasFoe) "--" else f"${percent(combatEval).round}%+d%%"

  def color(combatEval: Double, hasFoe: Boolean): Text =
    if ( ! hasFoe) Text.Grey
    else if (combatEval > 1.0) Text.Green
    else if (combatEval < 1.0) Text.Red
    else Text.Yellow
}
