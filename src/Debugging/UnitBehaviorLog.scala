package Debugging

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import java.io.BufferedWriter
import java.io.FileWriter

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

  private def logFile: String = With.bwapiData.write + "/unit-focus.log"

  def reset(): Unit = {
    try writer.foreach(_.close()) catch { case _: Exception => }
    writer = None
    focusId = None
    lastChain = ""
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
  def note(unit: FriendlyUnitInfo, chain: => String): Unit = {
    if ( ! With.umsMode) return

    if (focusId.isEmpty)
      focusId = focusOverride.orElse(pickFocus(eligibleUnits()))
    if ( ! focusId.contains(unit.id) || chain == lastChain) return

    lastChain = chain
    try {
      val out = writer.getOrElse {
        val fresh = new BufferedWriter(new FileWriter(logFile, false))
        writer = Some(fresh)
        fresh
      }
      out.write(format(With.frame, unit.id, chain) + "\n")
      if (With.frame % 24 == 0) out.flush()
    } catch { case _: Exception => }
  }
}
