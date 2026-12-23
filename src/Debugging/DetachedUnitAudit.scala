package Debugging

import Debugging.Visualizations.Forces
import Lifecycle.With
import Micro.Coordination.Pathing.MicroPathing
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

  /** Push-vs-force-sum divergence beyond which a live push counts as
    * overriding the unit's own movement sum (follow-up plan point 1). */
  val divergenceThresholdDeg: Double = 30.0

  /** Absolute angular divergence in degrees, wrapped to 0..180 (pure). */
  def angleDivergenceDeg(aRadians: Double, bRadians: Double): Double = {
    val twoPi = 2.0 * Math.PI
    var diff = (aRadians - bRadians) % twoPi
    if (diff > Math.PI) diff -= twoPi
    if (diff < -Math.PI) diff += twoPi
    Math.abs(diff) * 180.0 / Math.PI
  }

  /** A push overrides when one is live this frame and aims more than
    * the threshold away from the force sum (pure). */
  def pushOverrides(pushActive: Boolean, divergenceDeg: Double): Boolean =
    pushActive && divergenceDeg > divergenceThresholdDeg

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
      // Followed-push radians vs force sum at perform time (plan point 1);
      // pushes below own priority are not followed, so they read as none.
      val pushRad = if (unit.agent.receivedPushPriority() >= unit.agent.priority) MicroPathing.getPushRadians(unit) else None
      val sumForce = unit.agent.forces.sum
      val travelForce = unit.agent.forces(Forces.travel)
      val pushingForce = unit.agent.forces(Forces.pushing)
      val degOf = (rad: Double) => (rad * 180.0 / Math.PI).toInt.toString
      val pushDeg = pushRad.map(degOf).getOrElse("-")
      val sumDeg = if (sumForce.lengthSquared > 0) degOf(sumForce.radians) else "-"
      val divDeg = if (pushRad.isDefined && sumForce.lengthSquared > 0)
        angleDivergenceDeg(pushRad.get, sumForce.radians).toInt else -1
      val overrides = pushOverrides(pushRad.isDefined, divDeg.toDouble)
      val lenOf = (f: Mathematics.Physics.Force) => f"${f.lengthFast}%.2f"
      synchronized {
        Files.write(
          Paths.get(With.bwapiData.write + "/detached-unit.log"),
          s"${With.frame} ${unit.id} @${unit.pixel} -> $slotText allyEdge=${fmt(allyEdgePx)} enemyEdge=${fmt(enemyEdgePx)} holding=$holding slotError=${unit.slotError} pushPri=${unit.agent.receivedPushPriority()} agentPri=${unit.agent.priority} pushDeg=$pushDeg sumDeg=$sumDeg divDeg=$divDeg override=$overrides travelLen=${lenOf(travelForce)} travelDeg=${if (travelForce.lengthSquared > 0) degOf(travelForce.radians) else "-"} pushingLen=${lenOf(pushingForce)} pushingDeg=${if (pushingForce.lengthSquared > 0) degOf(pushingForce.radians) else "-"} detached=$detached chain=$chain\n".getBytes(StandardCharsets.UTF_8),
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
