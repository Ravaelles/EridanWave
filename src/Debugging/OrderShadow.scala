package Debugging

import Lifecycle.PerGame

import scala.collection.mutable

/**
 * Order shadow (predicted-vs-claimed orders, counted all game, reported
 * once): every duel frame tallies the kernel-predicted order against
 * the dispatch-claimed one ("-" for survival and unclaimed frames).
 * Agreement is the healthy state - the kernel specifies, the table
 * executes. A mismatch pair names the phase the kernel misreads, so
 * the per-order migrations know which decider to subsume first.
 * Per-game state (reset with the rest); read the rate, then the pairs.
 */
object OrderShadow extends PerGame {

  private val pairs = new mutable.HashMap[String, Int]().withDefaultValue(0)
  private var frames = 0

  override def reset(): Unit = {
    pairs.clear()
    frames = 0
  }

  /** One duel frame: the kernel's order and the dispatch's order.
    * Slept frames never tally (owner order): the legs never ran, so a
    * kernel-vs-dispatch split on them names the sleep rhythm, never a
    * disagreement - 15Drag proved it with 93% of Engage>Move unready.
    * Acting frames only; the rate reads what the game executed. */
  def tally(predictedKey: String, claimedKey: String, ready: Boolean = true): Unit = {
    if ( ! ready) return

    frames += 1
    pairs(predictedKey + ">" + claimedKey) += 1
  }

  /** Agreement share, in percent: predicted and claimed read the same. */
  def agreeRate: Int =
    if (frames == 0) 100
    else pairs.toSeq.filter { case (pair, _) => val sides = pair.split(">", -1); sides(0) == sides(1) }.map(_._2).sum * 100 / frames

  /** Worst mismatch pairs first, agreement excluded. */
  def topSplits(maxRows: Int = 3): Seq[(String, Int)] =
    pairs.toSeq.filter { case (pair, _) => val sides = pair.split(">", -1); sides(0) != sides(1) }.sortBy(-_._2).take(maxRows)

  /** Agreement rate plus the worst splits, or the quiet ledger. */
  def summary(maxRows: Int = 3): String = {
    if (frames == 0) return "### Order shadow: no duels"

    val splits = topSplits(maxRows).map { case (pair, count) => s"$pair $count" }.mkString(", ")
    if (splits.isEmpty) return s"### Order shadow: $agreeRate% agree (${frames}f)"

    s"### Order shadow: $agreeRate% agree (${frames}f); splits: $splits"
  }
}
