package Macro.Actions

import scala.collection.mutable

/**
 * Expansion reasons ledger (owner order): every allowance to
 * build the next base names its reason at the seam
 * (`MacroActions.expand*`), and the ledger renders on the
 * CherryVis board as `Expansions: 2(Enemy went FFE),
 * 3(Enemy contained), 4(Minerals allows)`. The first reason
 * recorded for a base number wins - allowances re-issue every
 * frame, and the moment that first let the base happen is the
 * reason worth keeping. Sites that pass no reason render the
 * index fallback (natural for the second base, expansion past
 * it), so an unwired allowance is visible debt on the board,
 * never a silent gap.
 */
object ExpansionReasons {

  private val reasons = mutable.LinkedHashMap.empty[Int, String]

  /** Fallback label for allowances that name no reason yet. */
  def fallback(baseNumber: Int): String =
    if (baseNumber <= 2) "Natural expansion" else "Expansion"

  /** Record the allowance of base `baseNumber` under `reason`
    * (first reason wins; empty reasons take the fallback). */
  def note(baseNumber: Int, reason: String): Unit =
    if ( ! reasons.contains(baseNumber))
      reasons(baseNumber) = if (reason.nonEmpty) reason else fallback(baseNumber)

  /** Board rendering: `2(Enemy went FFE), 3(Enemy contained)`. Only
    * allowances whose base number is already confirmed built render -
    * a noted allowance whose town hall never materialized stays
    * invisible instead of locking in a phantom reason. */
  def render(confirmedBases: Int): String =
    reasons.toSeq.filter(_._1 <= confirmedBases).sortBy(_._1).map { case (n, r) => s"$n($r)" }.mkString(", ")

  def reset(): Unit = reasons.clear()
}
