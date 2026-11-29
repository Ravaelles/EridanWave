package Debugging

import Lifecycle.PerGame

import scala.collection.mutable

/**
 * Retreat-split ledger (which non-verdict leg ordered the retreat, one
 * integer per unit per frame, reported once per game): the technique
 * orders Flee on three legs - the held verdict, the re-engage latch, the
 * bare permission. The verdict leg owns agreement by construction (it
 * reads heldArmy itself), so only the latch and the permission can split
 * from the verdict, and only they bump, and only while the army verdict
 * says fight. Single frames are release noise - the bus absorbs 24 - so
 * only a streak past the threshold reports. A healthy merge never trips
 * it: every retreat arrives through the verdict. Per-game state (reset
 * with the rest); read the summary, not the frames.
 */
object RetreatSplit extends PerGame {

  /** Consecutive frames past which a split is doctrine, not release. */
  val sustainedFrames: Int = 12

  private val latchStreak = new mutable.HashMap[Int, (Int, Int)]()
  private val permissionStreak = new mutable.HashMap[Int, (Int, Int)]()
  private val classById = new mutable.HashMap[Int, String]()

  override def reset(): Unit = {
    latchStreak.clear()
    permissionStreak.clear()
    classById.clear()
  }

  /** Latch leg ordered Flee while the army verdict said fight. */
  def bumpLatch(unitId: Int, unitClass: String, frame: Int): Unit = {
    bump(latchStreak, unitId, unitClass, frame)
  }

  /** Permission leg ordered Flee while the army verdict said fight. */
  def bumpPermission(unitId: Int, unitClass: String, frame: Int): Unit = {
    bump(permissionStreak, unitId, unitClass, frame)
  }

  private def bump(streaks: mutable.HashMap[Int, (Int, Int)], unitId: Int, unitClass: String, frame: Int): Unit = {
    val (lastFrame, streak) = streaks.getOrElse(unitId, (frame - 1, 0))
    val next = if (frame == lastFrame + 1) streak + 1 else 1
    streaks(unitId) = (frame, next)
    classById(unitId) = unitClass
  }

  private def worst(streaks: mutable.HashMap[Int, (Int, Int)]): Int =
    if (streaks.isEmpty) 0 else streaks.values.map(_._2).max

  /** Worst sustained latch-without-verdict streak, in frames. */
  def worstLatch: Int = worst(latchStreak)

  /** Worst sustained permission-without-verdict streak, in frames. */
  def worstPermission: Int = worst(permissionStreak)

  /** Which non-verdict leg owns a Flee frame, if any. */
  sealed trait SplitLeg

  /** The re-engage latch held Flee past the verdict. */
  case object LatchLeg extends SplitLeg

  /** The bare permission fled without the verdict. */
  case object PermissionLeg extends SplitLeg

  /**
   * Split attribution (pure flags for the suite): a frame splits only
   * when the technique flees and the army verdict says fight - then the
   * first firing leg owns it, latch before permission like the ladder.
   * A fleeing frame neither leg claims reports nothing instead of
   * misattributing: the numbers must never lie about the merge.
   */
  def attribute(fleeing: Boolean, heldArmy: Boolean, latchRetreat: Boolean, retreatPermitted: Boolean): Option[SplitLeg] =
    if ( ! fleeing || heldArmy) None
    else if (latchRetreat) Some(LatchLeg)
    else if (retreatPermitted) Some(PermissionLeg)
    else None

  private def offenders(streaks: mutable.HashMap[Int, (Int, Int)], maxRows: Int): String =
    streaks.toSeq.filter(_._2._2 >= sustainedFrames).sortBy(-_._2._2).take(maxRows)
      .map { case (id, (_, frames)) => s"${classById.getOrElse(id, "?")} #$id ${frames}f" }
      .mkString(", ")

  /** Top sustained offenders per leg, or the all-clear. */
  def summary(maxRows: Int = 3): String = {
    val latch = offenders(latchStreak, maxRows)
    val permission = offenders(permissionStreak, maxRows)
    if (latch.isEmpty && permission.isEmpty) return "### Retreat split: none"

    "### Retreat split: " +
      (if (latch.nonEmpty) s"latch-without-verdict $latch" else "") +
      (if (latch.nonEmpty && permission.nonEmpty) "; " else "") +
      (if (permission.nonEmpty) s"permission-without-verdict $permission" else "")
  }
}
