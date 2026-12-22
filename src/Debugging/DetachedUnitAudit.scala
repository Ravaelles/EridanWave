package Debugging

import Lifecycle.With
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths, StandardOpenOption}

/**
 * Detachment detector (owner order 2026-12-22): every five frames,
 * for the dragoon nearest the enemy, log its behavior chain with
 * the three distances that define whether it is tearing away from
 * the pack - nearest ally (edge), nearest enemy (edge) and its
 * formation slot (center) - plus whether the formation hold is in
 * force. A unit flagged DETACHED is more than one tile from its
 * nearest ally AND more than one tile from its slot while the hold
 * still forbids breaking formation: that combination should be
 * impossible, so every occurrence is evidence about why emergent
 * formation fails. Diagnostic only, env-gated
 * (ERIDANWAVE_DETACHED_AUDIT=1), writes bwapi-data/write/
 * detached-unit.log; never throws into gameplay.
 */
object DetachedUnitAudit {

  lazy val enabled: Boolean =
    scala.sys.env.get("ERIDANWAVE_DETACHED_AUDIT").contains("1")

  val allyEdgeTiles: Double = 1.0
  val slotTiles: Double = 1.0
  val sampleEveryFrames: Int = 5

  /** Pure detachment predicate (suite-pinned): holding formation,
    * beyond one tile (edge-to-edge) from the nearest ally, and
    * beyond one tile (center) from its slot. */
  def isDetached(nearestAllyEdgePx: Double, slotDistancePx: Double, holdingFormation: Boolean): Boolean =
    holdingFormation && nearestAllyEdgePx > allyEdgeTiles * 32.0 && slotDistancePx > slotTiles * 32.0

  def audit(unit: FriendlyUnitInfo): Unit = {
    if (!enabled || With.frame % sampleEveryFrames != 0) return

    try {
      if (!TempUnitLog.selectedUnit().contains(unit)) return

      val allyEdgePx = unit.matchups.allies.view
        .map(u => unit.pixelDistanceEdge(u.pixel)).reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
      val enemyEdgePx = Mathematics.Maff.minBy(unit.matchups.enemies)(e => unit.pixelDistanceEdge(e.pixel))
        .map(e => unit.pixelDistanceEdge(e.pixel)).getOrElse(Double.PositiveInfinity)
      val slot = unit.agent.station.pixel
      val slotPx = slot.map(unit.pixelDistanceCenter).getOrElse(-1.0)
      val holding = ! unit.agent.packEngagedLatched
      val detached = slot.isDefined && isDetached(allyEdgePx, slotPx, holding)
      val chain = unit.agent.actionLog.map { case (frame, action) => s"$frame-$action" }.mkString("/")
      val slotText = slot.map(p => s"$p d=${slotPx.toInt}").getOrElse("-")
      val fmt = (v: Double) => if (v.isInfinity) "inf" else v.toInt.toString
      synchronized {
        Files.write(
          Paths.get(With.bwapiData.write + "/detached-unit.log"),
          s"${With.frame} ${unit.id} @${unit.pixel} -> $slotText allyEdge=${fmt(allyEdgePx)} enemyEdge=${fmt(enemyEdgePx)} holding=$holding slotError=${unit.slotError} pushPri=${unit.agent.receivedPushPriority()} detached=$detached chain=$chain\n".getBytes(StandardCharsets.UTF_8),
          StandardOpenOption.CREATE, StandardOpenOption.APPEND)
      }
    } catch { case _: Exception => }
  }

  def reset(): Unit = synchronized {
    if (enabled) {
      try Files.deleteIfExists(Paths.get(With.bwapiData.write + "/detached-unit.log"))
      catch { case _: Exception => }
    }
  }
}
