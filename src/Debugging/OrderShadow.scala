package Debugging

import Lifecycle.PerGame

import scala.collection.mutable

/**
 * Order shadow (predicted-vs-claimed orders, counted all game, reported
 * once): every duel frame tallies the kernel-predicted order against
 * the dispatch-claimed one ("-" for survival and unclaimed frames).
 * Agreement is the healthy state - the kernel specifies, the table
 * executes. A cross-family mismatch pair (a claimed order against a
 * different prediction) names the phase the kernel misreads, so the
 * per-order migrations know which decider to subsume first. Bare
 * abstention is a hold, never a disagreement - unclaimed frames
 * summarize as holds below (their census lives in the state shadow),
 * only a fought-against prediction reports as a split.
 * Per-game state (reset with the rest); read the rate, then the pairs.
 */
object OrderShadow extends PerGame {

  private val pairs = new mutable.HashMap[String, Int]().withDefaultValue(0)
  private var frames = 0
  private val statePairs = new mutable.HashMap[String, Int]().withDefaultValue(0)
  private var stateFrames = 0
  private var claimedFrames = 0
  private val unclaimedByState = new mutable.HashMap[String, Int]().withDefaultValue(0)

  override def reset(): Unit = {
    pairs.clear()
    frames = 0
    statePairs.clear()
    stateFrames = 0
    claimedFrames = 0
    unclaimedByState.clear()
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
    if (claimedKey == "-") unclaimedByState(predictedKey) += 1
    else claimedFrames += 1
  }

  /** State agreement share, in percent: agreement over claimed frames -
    * unclaimed frames read below, never in the rate. */
  def stateAgreeRate: Int =
    if (claimedFrames == 0) 100
    else statePairs.toSeq.filter { case (pair, _) => val sides = pair.split(">", -1); sides(0) == sides(1) }.map(_._2).sum * 100 / claimedFrames

  /**
   * State agreement over claimed frames, unclaimed frames per state,
   * cross-family claims apart: an unclaimed frame names the state that
   * held no leg (approach, blind mill, total abstain), a cross-family
   * pair names the exclusivity the walk broke - the walk-technique gait
   * (Dodge-plus-March whatever the state says) reads here, never as a
   * violation. Both sections stay silent when empty.
   */
  def stateSummary(maxRows: Int = 3): String = {
    if (stateFrames == 0) return "### State shadow: no duels"

    val unclaimedTotal = unclaimedByState.toSeq.map(_._2).sum
    val unclaimed = unclaimedByState.toSeq.sortBy(-_._2).take(maxRows).map { case (state, count) => s"$state $count" }.mkString(", ")
    val cross = statePairs.toSeq.filter { case (pair, _) => val sides = pair.split(">", -1); sides(0) != sides(1) && sides(1) != "-" }.sortBy(-_._2).take(maxRows).map { case (pair, count) => s"$pair $count" }.mkString(", ")
    val tail =
      (if (unclaimedTotal > 0) s"; unclaimed: $unclaimed" else "") +
      (if (cross.nonEmpty) s"; cross-family: $cross" else "")
    s"### State shadow: $stateAgreeRate% agree (${claimedFrames}f claimed)$tail"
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

  /** Worst cross-family mismatch pairs first, agreement and bare
   * abstention excluded - a claimed "-" is a hold the state shadow
   * already counts, never a disagreement. */
  def topSplits(maxRows: Int = 3): Seq[(String, Int)] =
    pairs.toSeq.filter { case (pair, _) => val sides = pair.split(">", -1); sides(0) != sides(1) && sides(1) != "-" }.sortBy(-_._2).take(maxRows)

  /** Agreement rate plus the cross-family splits, or the quiet ledger:
   * full agreement reports the rate; bare abstention summarizes as
   * holds (its census lives in the state shadow below), never as
   * alarming splits. */
  def summary(maxRows: Int = 3): String = {
    if (frames == 0) return "### Order shadow: no duels"

    val splits = topSplits(maxRows).map { case (pair, count) => s"$pair $count" }.mkString(", ")
    if (splits.isEmpty) {
      if (agreeRate == 100) return s"### Order shadow: 100% agree (${frames}f)"

      return s"### Order shadow: $agreeRate% agree (${frames}f); no cross-family splits, rest unclaimed holds"
    }

    s"### Order shadow: $agreeRate% agree (${frames}f); splits: $splits"
  }
}
