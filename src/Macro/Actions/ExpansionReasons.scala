package Macro.Actions

import scala.collection.mutable

/**
 * Expansion reasons ledger (owner order): every allowance to
 * build the next base names its reason at the seam
 * (`MacroActions.expand*`), and the ledger renders on the
 * CherryVis board as `Expansions: 2(Enemy went FFE),
 * 3(Enemy contained), 4(Minerals allows)`. Allowances stay
 * PENDING (latest note wins - they re-issue every frame, so the
 * operative reason is the last one standing) and are promoted
 * into the ledger only when their base actually completes: a
 * never-built allowance never renders, and a superseded reason
 * cannot lock in ahead of the allowance that really built it.
 * Sites that pass no reason render the index fallback (natural
 * for the second base, expansion past it), so an unwired
 * allowance is visible debt on the board, never a silent gap.
 */
object ExpansionReasons {

  private val reasons = mutable.LinkedHashMap.empty[Int, String]
  private val pending = mutable.HashMap.empty[Int, String]
  private var nextRefusal: String = ""

  /** Fallback label for allowances that name no reason yet. */
  def fallback(baseNumber: Int): String =
    if (baseNumber <= 2) "Natural expansion" else "Expansion"

  /** Record the allowance of base `baseNumber` under `reason`
    * (pending, latest wins; empty reasons take the fallback).
    * An allowance supersedes any recorded refusal. */
  def note(baseNumber: Int, reason: String): Unit = {
    nextRefusal = ""
    if ( ! reasons.contains(baseNumber))
      pending(baseNumber) = if (reason.nonEmpty) reason else fallback(baseNumber)
  }

  /** Record why the next base is currently refused (owner order
    * 2026-12-22): latest wins, rendered after the completed bases
    * as `next(<reason>)`; an empty reason clears it. The board row
    * is change-only, so a steady refusal renders once. */
  def refuse(reason: String): Unit = nextRefusal = reason

  /** Board rendering: `2(Enemy went FFE), 3(Enemy contained)`. First
    * promotes every pending allowance whose base number is already
    * confirmed built; unbuilt allowances stay invisible. */
  def render(confirmedBases: Int): String = {
    pending.keys.filter(_ <= confirmedBases).toSeq.sorted.foreach { n =>
      if ( ! reasons.contains(n)) reasons(n) = pending(n)
      pending.remove(n)
    }
    val done = reasons.toSeq.sortBy(_._1).map { case (n, r) => s"$n($r)" }.mkString(", ")
    if (nextRefusal.isEmpty) done
    else if (done.isEmpty) s"next($nextRefusal)"
    else s"$done, next($nextRefusal)"
  }

  def reset(): Unit = {
    reasons.clear()
    pending.clear()
    nextRefusal = ""
  }
}
