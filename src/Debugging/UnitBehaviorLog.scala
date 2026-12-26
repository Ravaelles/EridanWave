package Debugging

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import java.io.{BufferedWriter, FileOutputStream, OutputStreamWriter}
import java.nio.charset.StandardCharsets

/**
 * UMS focus-unit behavior log (owner order: the flap lives in the
 * order chains - analyze them after every UMS batch): while a UMS
 * game runs, record the oldest land combat unit's decision chain on
 * every change (dragoon preferred, so the 1v1 file follows the
 * duel); the batch copies the file next to the game log.
 * Ladder-exempt (long games, no mop-up duels to judge). Control:
 * behavior.txt ids (manual, mid-game editable, wins over
 * everything) or focusOverride for a targeted hull; empty manual
 * arming on UMS auto-picks the focus unit. Fresh per game through
 * the CherryVis.initialize reset seam. Never read by the bot - read
 * it with scripts/probe.py against the copied file, newest
 * behavior first. (Ported from f/step-a; PerGame replaced by the
 * house reset seam.)
 */
object UnitBehaviorLog {

  /** Manual focus override (unit id): when set, the log follows exactly
    * this hull instead of the auto-pick. Sticky for the session, like a
    * knob - reset clears only the auto-pick. */
  var focusOverride: Option[Int] = None

  private var focusId: Option[Int] = None
  private var lastChain: String = ""
  private var writer: Option[BufferedWriter] = None
  private var memoFrame: Int = Int.MinValue
  private var memoManualFocus: Option[Int] = None
  // First open of the game truncates (reset deleted the stale file);
  // a reopen after a transient IO failure appends (see BehaviorLog).
  private var openedThisGame = false

  private def logFile: String = With.bwapiData.write + "/unit-focus.log"

  /** Close the writer without touching the file (game-end flush-out;
    * the per-game reset deletes the stale file instead). */
  def close(): Unit = {
    try writer.foreach(_.close()) catch { case _: Exception => }
    writer = None
  }

  def reset(): Unit = {
    close()
    // Delete last game's file now, not lazily on first write: a game
    // with no focus rows must not leave a stale unit-focus.log for
    // the batch to copy and attribute to this game.
    try java.nio.file.Files.deleteIfExists(new java.io.File(logFile).toPath) catch { case _: Exception => }
    focusId = None
    lastChain = ""
    memoFrame = Int.MinValue
    memoManualFocus = None
    openedThisGame = false
  }

  /**
   * Auto-pick, oldest land combat unit dragoon-first (pure id flags for
   * the suite): candidates arrive pre-filtered (alive own land
   * warriors), so the pick is one min, never a game read. Dragoons own
   * the UMS duels, so they win over lower ids; mirrors fall back to
   * the oldest warrior and the file still follows one hull all game.
   */
  def pickFocus(units: Seq[(Int, Boolean)]): Option[Int] =
    Maff.minBy(units.view.filter(_._2))(_._1).map(_._1)
      .orElse(Maff.minBy(units)(_._1).map(_._1))

  /**
   * Manual focus pick (pure kernel for the suite): the smallest
   * eligible hull whose id behavior.txt arms explicitly. The "*"
   * wildcard arms every hull for BehaviorLog but pins no single
   * focus hull, and armed ids that are not eligible pick nothing.
   */
  def pickManualFocus(eligibleIds: Seq[Int], armedIds: Set[String]): Option[Int] = {
    val manual = eligibleIds.filter(id => armedIds.contains(id.toString))
    if (manual.isEmpty) None else Some(manual.min)
  }

  /** Focus row (pure strings for the suite): frame, unit, chain. */
  def format(frame: Int, unitId: Int, chain: String): String =
    s"$frame $unitId $chain"

  private def eligibleUnits(): Seq[(Int, Boolean)] =
    With.units.ours.view.filter(u =>
      u.alive && u.unitClass.isWarrior && ! u.flying).map(u =>
      (u.id, Protoss.Dragoon(u))).toSeq

  /**
   * Record the focus unit's chain, change-only: a flap reads as an
   * alternation instead of drowning in repeats. Called from the same
   * flush as the Probe Act rows, so the file and the game log agree
   * frame for frame. The chain is by-name: built only for the focus
   * hull on UMS maps, never on ladder.
   */
  /** Manual behavior.txt focus, memoized per frame (note() runs per
    * unit per frame; the eligible scan is army-wide): the arm file
    * refresh itself stays throttled inside BehaviorLog. */
  private def manualFocus(): Option[Int] = {
    if (memoFrame != With.frame) {
      memoFrame = With.frame
      memoManualFocus = pickManualFocus(eligibleUnits().map(_._1), BehaviorLog.armedUnitIds)
    }
    memoManualFocus
  }

  def note(unit: FriendlyUnitInfo, chain: => String): Unit = {
    if ( ! With.umsMode) return

    // Manual control wins over the latch (the documented contract):
    // a hull armed in behavior.txt mid-game, or focusOverride, takes
    // the log over from the auto-pick; arming nothing keeps the latch.
    val manual = manualFocus().orElse(focusOverride)
    if (manual.isDefined && ! focusId.contains(manual.get)) {
      focusId = manual
      lastChain = ""
    }
    // Focus death (review fix): a dead latched hull must release
    // the log so a fresh focus is picked - the latch previously
    // pointed at a corpse forever and logging silently stopped.
    if (focusId.isDefined && ! manual.contains(focusId.get) &&
      ! With.units.getId(focusId.get).exists(_.alive)) {
      focusId = None
      lastChain = ""
    }
    if (focusId.isEmpty)
      focusId = pickFocus(eligibleUnits())
    if ( ! focusId.contains(unit.id) || chain == lastChain) return

    try {
      val out = writer.getOrElse {
        val fresh = new BufferedWriter(new OutputStreamWriter(
          new FileOutputStream(logFile, openedThisGame), StandardCharsets.UTF_8))
        openedThisGame = true
        writer = Some(fresh)
        fresh
      }
      out.write(format(With.frame, unit.id, chain) + "\n")
      if (With.frame % 24 == 0) out.flush()
      // Only a landed row may suppress retries: marking the chain
      // before the write lost it forever after one transient failure.
      lastChain = chain
    } catch {
      case _: Exception =>
        // Drop the broken writer so the next focus note reopens the
        // file instead of throwing-and-swallowing all game.
        close()
    }
  }
}
