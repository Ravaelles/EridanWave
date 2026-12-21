package Debugging.Visualizations

import bwapi.Text

/**
 * Combat-evaluation readout (owner order, ported from f/step-a where
 * the label reads confidence11): here it renders the local strength
 * ratio `unit.combatEval()` (1.0 parity, 1.5 at +50%) as a signed
 * percent - green ahead, red behind, yellow even, gray "--" with no
 * enemy to read. Display only in this tree: no decision reads the
 * ratio (settle uses contact state and skim globals). No background box.
 */
object CombatEvalLabel {

  /** Signed percent advantage over parity (unrounded; text() rounds it
    * for display and color() reads the rounded value, so text and
    * color never disagree at the edges: +0% is always yellow). */
  def percent(combatEval: Double): Double =
    (combatEval - 1.0) * 100.0

  def text(combatEval: Double, hasFoe: Boolean): String =
    if ( ! hasFoe) "--" else f"${percent(combatEval).round}%+d%%"

  def color(combatEval: Double, hasFoe: Boolean): Text =
    if ( ! hasFoe) Text.Grey
    else percent(combatEval).round match {
      case p if p > 0 => Text.Green
      case p if p < 0 => Text.Red
      case _ => Text.Yellow
    }
}
