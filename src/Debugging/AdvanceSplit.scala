package Debugging

import Lifecycle.PerGame

import scala.collection.mutable

/**
 * Advance-split ledger (which advance owned the fighting frame, counted
 * all game, reported once): the technique and the duel compute advance
 * separately, and FightFlow routes one or the other per stage. A claimed
 * fighting frame riding exactly one advance means the two computations
 * disagree where it matters - the duel-ownership phases only (Shoot,
 * Kite, Dress, Close); survival, verdict, feet and prey run on their
 * own authority. Single frames are release noise, so only a streak past
 * the threshold reports. Per-game state (reset with the rest); read the
 * summary, not the frames.
 */
object AdvanceSplit extends PerGame {

  /** Consecutive frames past which a split is doctrine, not release. */
  val sustainedFrames: Int = 12

  /** Duel-ownership phases: both advances claim relevance here. */
  def counts(phaseKey: String): Boolean =
    phaseKey == "Shoot" || phaseKey == "Kite" || phaseKey == "Dress" || phaseKey == "Close"

  private val techStreak = new mutable.HashMap[Int, (Int, Int)]()
  private val duelStreak = new mutable.HashMap[Int, (Int, Int)]()
  private val classById = new mutable.HashMap[Int, String]()

  override def reset(): Unit = {
    techStreak.clear()
    duelStreak.clear()
    classById.clear()
  }

  /** Technique said duel while the duel computation said wait. */
  def bumpTechOnly(unitId: Int, unitClass: String, frame: Int): Unit = {
    bump(techStreak, unitId, unitClass, frame)
  }

  /** Duel said duel while the technique computation said wait. */
  def bumpDuelOnly(unitId: Int, unitClass: String, frame: Int): Unit = {
    bump(duelStreak, unitId, unitClass, frame)
  }

  private def bump(streaks: mutable.HashMap[Int, (Int, Int)], unitId: Int, unitClass: String, frame: Int): Unit = {
    val (lastFrame, streak) = streaks.getOrElse(unitId, (frame - 1, 0))
    val next = if (frame == lastFrame + 1) streak + 1 else 1
    streaks(unitId) = (frame, next)
    classById(unitId) = unitClass
  }

  private def worst(streaks: mutable.HashMap[Int, (Int, Int)]): Int =
    if (streaks.isEmpty) 0 else streaks.values.map(_._2).max

  /** Worst sustained tech-without-duel streak, in frames. */
  def worstTechOnly: Int = worst(techStreak)

  /** Worst sustained duel-without-tech streak, in frames. */
  def worstDuelOnly: Int = worst(duelStreak)

  private def offenders(streaks: mutable.HashMap[Int, (Int, Int)], maxRows: Int): String =
    streaks.toSeq.filter(_._2._2 >= sustainedFrames).sortBy(-_._2._2).take(maxRows)
      .map { case (id, (_, frames)) => s"${classById.getOrElse(id, "?")} #$id ${frames}f" }
      .mkString(", ")

  /** Top sustained offenders per direction, or the all-clear. */
  def summary(maxRows: Int = 3): String = {
    val tech = offenders(techStreak, maxRows)
    val duel = offenders(duelStreak, maxRows)
    if (tech.isEmpty && duel.isEmpty) return "### Advance split: none"

    "### Advance split: " +
      (if (tech.nonEmpty) s"tech-without-duel $tech" else "") +
      (if (tech.nonEmpty && duel.nonEmpty) "; " else "") +
      (if (duel.nonEmpty) s"duel-without-tech $duel" else "")
  }
}
