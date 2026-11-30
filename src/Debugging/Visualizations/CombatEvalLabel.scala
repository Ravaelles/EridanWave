package Debugging.Visualizations

import bwapi.Color

/**
 * Combat-evaluation readout (owner order): the last per-hull verdict
 * (confidence11, [-1, 1]) as percent strength relative to the enemy.
 * +1.0 is maximum advantage (the foe barely registers), 0.0 is even,
 * -1.0 is doomed - it blends skim odds with the sim, not raw counts.
 * Display multiplies by ten (-10/+10), two decimals: a hull at +5.00%
 * holds half the maximum edge. Green ahead, red behind, yellow even,
 * gray "--" with no enemy to read (never confidence: an idle hull
 * defaults to +1.0).
 */
object CombatEvalLabel {

  /** Display scale: ten points per confidence side. */
  val percentPerSide: Double = 10.0

  def percent(confidence11: Double): Double =
    confidence11 * percentPerSide

  def text(confidence11: Double, hasFoe: Boolean): String =
    if ( ! hasFoe) "--" else f"${percent(confidence11)}%+.2f%%"

  def color(confidence11: Double, hasFoe: Boolean): Color =
    if ( ! hasFoe) Colors.DefaultGray
    else if (confidence11 > 0.0) Colors.NeonGreen
    else if (confidence11 < 0.0) Colors.NeonRed
    else Colors.NeonYellow
}
