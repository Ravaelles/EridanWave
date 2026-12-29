package Debugging

import Lifecycle.With
import Micro.Coordination.Pathing.MicroPathing
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths, StandardOpenOption}
import scala.collection.mutable

/**
 * Temporary per-unit behavior-sequence log (owner order
 * 2026-12-21): when a problem survives two fix attempts (or the
 * behavior is opaque earlier), log the most-related unit's act
 * sequence - here the dragoon nearest the enemy, recomputed per
 * frame - to bwapi-data/write/temp-unit.log, in the same chain
 * format CherryVis decisions use, and READ the sequence before
 * theorizing the next fix. Gated by ERIDANWAVE_TEMP_UNIT_LOG=1.
 *
 * The call site in Combat.perform stays in the code permanently:
 * when not needed, leave the env unset (do not delete the line).
 */
object TempUnitLog {

  // File arm (probe.txt pattern): scbw/Wine launchers do not reliably
  // propagate ERIDANWAVE_* env into the bot JVM (measured 2026-12-26:
  // env-armed ladder game produced no temp-unit.log), so an arm file
  // in bwapi-data/write arms it too: "1" = selected-unit mode,
  // "all" = every dragoon every frame.
  // Memoized once (review fix): enabled/logAll read this single
  // snapshot instead of re-reading the file per lazy val.
  private lazy val fileArm: String = try {
    // Write dir (local wine path; per-game fresh on scbw, so the
    // read dir is the scbw-reachable arm - bot read/ is copied
    // into the game bwapi-data/read at launch).
    val fromWrite = java.nio.file.Paths.get(With.bwapiData.write + "/temp-log.txt")
    val fromRead = java.nio.file.Paths.get(With.bwapiData.read + "/temp-log.txt")
    val f = if (java.nio.file.Files.exists(fromWrite)) fromWrite else fromRead
    if (java.nio.file.Files.exists(f))
      new String(java.nio.file.Files.readAllBytes(f), StandardCharsets.UTF_8).trim
    else ""
  } catch { case _: Exception => "" }

  lazy val enabled: Boolean =
    scala.sys.env.get("ERIDANWAVE_TEMP_UNIT_LOG").contains("1") || fileArm == "1" || fileArm == "all"

  /** Log EVERY dragoon every frame (no dedup) - for population
    * distance-to-slot distributions across a whole approach. */
  lazy val logAll: Boolean =
    scala.sys.env.get("ERIDANWAVE_TEMP_UNIT_LOG_ALL").contains("1") || fileArm == "all"

  private var selectedFrame: Int = Int.MinValue
  private var selected: Option[FriendlyUnitInfo] = None
  private val lastByUnit = mutable.HashMap.empty[Int, String]

  /** Change-only dedup (pure for the suite). */
  def shouldLog(previous: String, chain: String): Boolean = chain != previous

  /** The unit to trace this frame: the dragoon closest to any enemy
    * (ties by id), cached per frame. None when no dragoon lives. */
  def selectedUnit(): Option[FriendlyUnitInfo] = {
    if (selectedFrame != With.frame) {
      selectedFrame = With.frame
      // Diagnostics must never throw into gameplay: any failure in
      // selection reads as "no unit selected this frame".
      selected = try {
        With.units.ours.view
          .filter(u => u.alive && Protoss.Dragoon(u)).toSeq
          .sortBy(u => (nearestEnemyEdgePx(u), u.id))
          .headOption
      } catch { case _: Exception => None }
    }
    selected
  }

  private def nearestEnemyEdgePx(unit: FriendlyUnitInfo): Double =
    Mathematics.Maff.minBy(unit.matchups.enemies)(e => unit.pixelDistanceEdge(e.pixel))
      .map(e => unit.pixelDistanceEdge(e.pixel)).getOrElse(Double.PositiveInfinity)

  /** Owner-order hook shape: `if (shouldTempLogThisUnitToFile(u)) logToTempFile(u)`. */
  def shouldTempLogThisUnitToFile(unit: FriendlyUnitInfo): Boolean =
    enabled && selectedUnit().contains(unit)

  def logToTempFile(unit: FriendlyUnitInfo): Unit = {
    // All computation inside the try: diagnostics never throw into
    // gameplay, and the dedup state advances only after a write
    // actually landed (a failed write is retried next change).
    try {
      val chain = unit.agent.actionLog.map { case (frame, action) => s"$frame-$action" }.mkString("/")
      synchronized {
        if (shouldLog(lastByUnit.getOrElse(unit.id, ""), chain)) {
          val station = unit.agent.station.pixel
          val stationText = station.map(p => s"$p d=${unit.pixelDistanceCenter(p).toInt}").getOrElse("-")
          Files.write(
            Paths.get(With.bwapiData.write + "/temp-unit.log"),
            s"${With.frame} ${unit.id} @${unit.pixel} -> $stationText $chain\n".getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE, StandardOpenOption.APPEND)
          lastByUnit(unit.id) = chain
        }
      }
    } catch { case _: Exception => }
  }

  /** Per-frame sample for logAll mode: frame, id, position, station
    * distance and last act - no dedup, callers gate by logAll. */
  def logSample(unit: FriendlyUnitInfo): Unit = {
    if ( ! logAll) return
    try {
      val station = unit.agent.station.pixel
      val stationText = station.map(p => s"$p d=${unit.pixelDistanceCenter(p).toInt}").getOrElse("-")
      val lastAct = unit.agent.actionLog.lastOption.map(_._2).getOrElse("-")
      // Push snapshot per frame (follow-up plan point 1): priority and
      // followed-push vs force-sum divergence, beside the act.
      val pushRad = if (unit.agent.receivedPushPriority() >= unit.agent.priority) MicroPathing.getPushRadians(unit) else None
      val sumForce = unit.agent.forces.sum
      val divDeg = if (pushRad.isDefined && sumForce.lengthSquared > 0)
        DetachedUnitAudit.angleDivergenceDeg(pushRad.get, sumForce.radians).toInt else -1
      synchronized {
        Files.write(
          Paths.get(With.bwapiData.write + "/temp-unit.log"),
          s"${With.frame} ${unit.id} @${unit.pixel} -> $stationText $lastAct stuck=${unit.framesFailingToMove}/${unit.framesFailingToAttack} pushPri=${unit.agent.receivedPushPriority()} agentPri=${unit.agent.priority} pushDiv=$divDeg sleepFor=${unit.sleepUntil - With.frame} ready=${unit.ready} order=${unit.order} toAttack=${unit.agent.toAttack.map(_.id).getOrElse(-1)} posture=${Micro.Agency.AgentActionLog.postureFor(lastAct)}\n".getBytes(StandardCharsets.UTF_8),
          StandardOpenOption.CREATE, StandardOpenOption.APPEND)
      }
    } catch { case _: Exception => }
  }

  def reset(): Unit = synchronized {
    selectedFrame = Int.MinValue
    selected = None
    lastByUnit.clear()
    if (enabled || logAll) {
      try Files.deleteIfExists(Paths.get(With.bwapiData.write + "/temp-unit.log"))
      catch { case _: Exception => }
    }
  }
}
