package Debugging

import Lifecycle.With

import java.io.{BufferedWriter, FileOutputStream, OutputStreamWriter}
import java.nio.charset.StandardCharsets

import scala.io.Source

/**
 * Full behavior-sequence recorder for traceless UMS maps: while the
 * Probe logs one line per CHANGE (repeats collapse, so alternations
 * hide), this writes every armed unit's decision chain every frame
 * to a temp file, so a cycle detector can count how often two
 * behaviors actually alternate. Armed by bwapi-data/write/behavior.txt
 * (unit ids, one per line, or * for all); zero cost and zero output
 * without it - the chain string is by-name and never built while
 * unarmed. The file is temp only (git-ignored, overwritten per game)
 * and never read by the bot - read it back with
 * scripts/detect-cycles.py.
 *
 * Convention: chains log the full act() string (behavior name plus any
 * parameter in parens, the Atlantis way - e.g. Retreating(No 40vs60)).
 * The slash stays reserved as the chain separator (no act() parameter
 * may contain one); the detector strips parens and sorts tokens, so a
 * drifting reason or insertion order never splits a real alternation.
 * (Ported from f/step-a; resets ride the CherryVis.initialize seam
 * here instead of PerGame.)
 */
object BehaviorLog {

  private var armedUnits = Set.empty[String]
  private var lastRefreshFrame = Int.MinValue
  private var writer: Option[BufferedWriter] = None
  // First open of the game truncates (the reset already deleted the
  // stale file); a reopen after a transient IO failure APPENDS, so
  // one hiccup cannot destroy the game's earlier evidence rows.
  private var openedThisGame = false

  private def logFile: String = With.bwapiData.write + "/behavior.log"

  private def armFile: String = With.bwapiData.write + "/behavior.txt"

  /** Arm-file lines (pure strings for the suite): trimmed, non-empty. */
  def parseArmed(lines: Seq[String]): Set[String] =
    lines.map(_.trim).filter(_.nonEmpty).toSet

  def note(unitId: Int, chain: => String): Unit = {
    if ( ! isArmed(unitId)) return

    try {
      val out = writer.getOrElse {
        val fresh = new BufferedWriter(new OutputStreamWriter(
          new FileOutputStream(logFile, openedThisGame), StandardCharsets.UTF_8))
        openedThisGame = true
        writer = Some(fresh)
        fresh
      }
      out.write(f"${With.frame} $unitId $chain\n")
      if (With.frame % 24 == 0) out.flush()
    } catch {
      case _: Exception =>
        // A broken writer must not keep swallowing rows all game:
        // drop it so the next armed note reopens the file fresh.
        close()
    }
  }

  /** Armed ids as of the last arm-file refresh (the UnitBehaviorLog
    * manual-focus read shares this one 24-frame-throttled refresh). */
  def armedUnitIds: Set[String] = {
    refresh()
    armedUnits
  }

  /** Close the writer without touching the file (game-end flush-out;
    * the per-game reset deletes the stale file instead). */
  def close(): Unit = {
    try writer.foreach(_.close()) catch { case _: Exception => }
    writer = None
  }

  private def isArmed(unitId: Int): Boolean = {
    refresh()
    armedUnits.contains("*") || armedUnits.contains(unitId.toString)
  }

  private def refresh(): Unit = {
    if (With.frame - lastRefreshFrame < 24 && lastRefreshFrame != Int.MinValue) return

    lastRefreshFrame = With.frame
    try {
      val file = new java.io.File(armFile)
      armedUnits = if (file.isFile) {
        val source = Source.fromFile(file)
        try parseArmed(source.getLines().toSeq) finally source.close()
      } else Set.empty
    } catch { case _: Exception => armedUnits = Set.empty }
  }

  def reset(): Unit = {
    close()
    // Delete last game's file now, not lazily on first write: an
    // unarmed game must not leave a stale behavior.log for the batch
    // to copy and attribute to this game.
    try java.nio.file.Files.deleteIfExists(new java.io.File(logFile).toPath) catch { case _: Exception => }
    armedUnits = Set.empty
    lastRefreshFrame = Int.MinValue
    openedThisGame = false
  }
}
