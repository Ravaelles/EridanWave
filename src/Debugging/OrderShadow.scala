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
  private val statePairs = new mutable.HashMap[String, Int]().withDefaultValue(0)
  private var stateFrames = 0

  override def reset(): Unit = {
    pairs.clear()
    frames = 0
    statePairs.clear()
    stateFrames = 0
    beClaims.clear()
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

  /**
   * State shadow (owner order, unit-state dispatch): every duel frame
   * tallies the kernel-predicted unit state against the state owning
   * the dispatch-claimed phase ("-" for survival and unclaimed).
   * Agreement is the healthy state - the state specifies, the family
   * executes. A mismatch pair names the exclusivity the dispatcher
   * breaks, so the P1 enforcement knows which family to close first.
   * Slept frames never tally, like the order shadow above.
   */
  def tallyState(predictedKey: String, claimedKey: String, ready: Boolean = true): Unit = {
    if ( ! ready) return

    stateFrames += 1
    statePairs(predictedKey + ">" + claimedKey) += 1
  }

  /** State agreement share, in percent. */
  def stateAgreeRate: Int =
    if (stateFrames == 0) 100
    else statePairs.toSeq.filter { case (pair, _) => val sides = pair.split(">", -1); sides(0) == sides(1) }.map(_._2).sum * 100 / stateFrames

  /** State agreement plus the worst offending pairs, or the quiet ledger. */
  def stateSummary(maxRows: Int = 3): String = {
    if (stateFrames == 0) return "### State shadow: no duels"

    val splits = statePairs.toSeq.filter { case (pair, _) => val sides = pair.split(">", -1); sides(0) != sides(1) }.sortBy(-_._2).take(maxRows).map { case (pair, count) => s"$pair $count" }.mkString(", ")
    if (splits.isEmpty) return s"### State shadow: $stateAgreeRate% agree (${stateFrames}f)"

    s"### State shadow: $stateAgreeRate% agree (${stateFrames}f); splits: $splits"
  }

  private val beClaims = new mutable.HashMap[String, Int]().withDefaultValue(0)

  /**
   * Legacy-brain shadow (owner order, unit-state dispatch P3): every
   * claimed Be* leaf tallies its name - the retirement question ("does
   * this brain ever own a frame no dispatch stage would?") gets numbers
   * instead of opinions. Non-Be claims never tally: movers and
   * kernels are not legacy brains. Counted, never gated - the next
   * batch that shows zero unique claims retires the brain.
   */
  def tallyBe(name: String): Unit = {
    if ( ! name.startsWith("Be")) return

    beClaims(name) += 1
  }

  /** Claimed frames per legacy brain, most vocal first, or the quiet ledger. */
  def beSummary(maxRows: Int = 8): String = {
    if (beClaims.isEmpty) return "### Be shadow: no legacy claims"

    val rows = beClaims.toSeq.sortBy(-_._2).take(maxRows).map { case (name, count) => s"$name $count" }.mkString(", ")
    s"### Be shadow: $rows"
  }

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
