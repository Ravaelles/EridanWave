package Debugging.Visualizations

import bwapi.Text

/**
 * Combat-evaluation readout (owner order): the last per-hull verdict
 * (confidence11, [-1, 1]) as percent strength relative to the enemy.
 * +1.0 is maximum advantage (the foe barely registers), 0.0 is even,
 * -1.0 is doomed - it blends skim odds with the sim, not raw counts.
 * Display is an integer (-10/+10, rounded, no decimals); the font
 * carries green ahead, red behind, yellow even, gray "--" with no enemy
 * to read (never confidence: an idle hull defaults to +1.0). No
 * background box.
 */
object CombatEvalLabel {

  /** Display scale: ten points per confidence side. */
  val percentPerSide: Double = 10.0

  def percent(confidence11: Double): Double =
    confidence11 * percentPerSide

  def text(confidence11: Double, hasFoe: Boolean): String =
    if ( ! hasFoe) "--" else f"${percent(confidence11).round}%+d%%"

  def color(confidence11: Double, hasFoe: Boolean): Text =
    if ( ! hasFoe) Text.Grey
    else if (confidence11 > 0.0) Text.Green
    else if (confidence11 < 0.0) Text.Red
    else Text.Yellow
}
