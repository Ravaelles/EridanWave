package Micro.Actions.Protoss.DarkTemplar

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets
import Utilities.{Latch, ?}

/**
 * DT cannon avoidance (owner order 2026-12-24, ported from
 * EriWave2's DTAvoidCannon): a Dark Templar absolutely never
 * enters a completed enemy Photon Cannon's ground. Remembered
 * completed cannons (likelyStillThere, fog included) keep the
 * blade outside 7.65 tiles edge-to-edge - latched until clear
 * past eight, wound-scaled - stepping straight back out whenever
 * momentum carries it deeper. A goal past the cannon slides the
 * blade ALONG the keep-out ring (tangent step) instead of
 * holding face to the gun: around the cannon to buildings the
 * gun does not cover, never into its reach. Inside the ring it
 * may still swipe prey already at its feet; it never circles,
 * pushes or hunts past the gun. Unfinished cannons are neither
 * guns nor eyes and stay prey for the snipe leg in BeDarkTemplar.
 * Execution slot: the Fight chain, BeDarkTemplar brain position
 * (decision.set + Commander.move seam, like BeCarrier/BeDetector
 * tail writers); it demotes generic Combat approach for this
 * frame only - the intent terminus and slots are untouched.
 */
object DTAvoidCannon {

  /** Keep-out edge, in tiles (owner order): inside this of a
    * completed cannon the blade is on the gun's ground. */
  val keepOutTiles: Double = 7.65

  /** Release edge, in tiles: past this the hunt owns the blade
    * again - latch entry at the keep-out, release a stride past. */
  val releaseTiles: Double = 8.0

  /** Wound bonus cap, in tiles (owner order): the keep-out grows
    * by woundPercentBonus(0, 2.5) - a whole blade keeps the base
    * edge, a bleeding one backs out up to two and a half tiles
    * further. One kernel reads it (effectiveKeepOut below). */
  val woundBonusMaxTiles: Double = 2.5

  /** Effective keep-out (pure tiles for the suite): base edge
    * plus the wound-scaled bonus. */
  def effectiveKeepOut(woundBonusTiles: Double): Double =
    keepOutTiles + woundBonusTiles

  /** Effective release (pure tiles for the suite): the release
    * edge rides the same bonus, so the latch band never inverts. */
  def effectiveRelease(woundBonusTiles: Double): Double =
    releaseTiles + woundBonusTiles

  /** Stillness step-back, in tiles (owner order): latched at the
    * ring and rooted two frames running, the blade eases this
    * far further out instead of breathing on the edge while the
    * hunt recommits it inward every few frames. */
  val stillStepTiles: Double = 0.1

  /** Stillness window, in frames (owner order): the position must
    * not change across this window for the ease-out to fire. */
  val stillFrames: Int = 2

  /** Still for the window (pure tiles for the suite). */
  def stillEnough(movedTiles: Double): Boolean = movedTiles <= 0.0

  /** Inside the keep-out (pure tiles for the suite). */
  def insideKeepOut(distTiles: Double, woundBonusTiles: Double): Boolean =
    distTiles < effectiveKeepOut(woundBonusTiles)

  private val avoiding = new Latch

  /** Latched avoid (per-unit state): enter sharp at the effective
    * keep-out, hold until clear past the effective release edge,
    * so boundary breathing never trades hold/step-out frames
    * with the hunt. */
  def avoidLatched(unitId: Int, distTiles: Double, woundBonusTiles: Double): Boolean =
    avoiding(
      unitId,
      fires    = insideKeepOut(distTiles, woundBonusTiles),
      releases = distTiles > effectiveRelease(woundBonusTiles),
      initial  = insideKeepOut(distTiles, woundBonusTiles))

  def reset(): Unit = avoiding.reset()

  /** Completed remembered cannon (UnitInfo-level): unfinished
    * shells are prey ground, never keep-out ground. */
  def isCompletedCannon(u: UnitInfo): Boolean =
    Protoss.PhotonCannon(u) && u.complete

  /** Mean half-extent of a unit's box, in pixels (thin game seam,
    * same read as the standoff circle seam). */
  def halfExtentPx(u: UnitInfo): Double =
    (u.unitClass.dimensionLeft + u.unitClass.dimensionRightExclusive +
      u.unitClass.dimensionUp + u.unitClass.dimensionDownExclusive) / 4.0

  /**
   * Circle radius in pixels (pure numbers for the suite): the
   * keep-out band is measured box-edge to box-edge, but the
   * tangent slide runs on centers - so the rim sits the
   * keep-out distance past the gun's own box plus the hull's box.
   */
  def circleRadiusPx(keepOutTiles: Double, gunHalfPx: Double, ownHalfPx: Double): Double =
    keepOutTiles * 32.0 + gunHalfPx + ownHalfPx

  /** Tangent slide step, in radians (owner order): how far along
    * the approach circle one slide aims - small on purpose, so
    * re-aiming every frame drifts around the gun instead of
    * switching sides across the diameter. */
  val tangentStepRadians: Double = 0.35

  /**
   * Tangent point (pure pixels for the suite, owner order): the
   * point ON the keep-out circle one slide ahead when the goal
   * stands past the gun - moving parallel along the circle walks
   * around the cannon instead of into it. The aim rotates from
   * the hull's own angle toward the goal's angle by at most one
   * slide step, so re-aiming every frame advances around the
   * circle on the goal side and never chords through the middle.
   */
  def tangentPoint(own: Pixel, center: Pixel, radiusPx: Double, goal: Pixel): Pixel = {
    val dx = own.x - center.x
    val dy = own.y - center.y
    val base = math.atan2(dy, dx)
    val goalAngle = math.atan2(goal.y - center.y, goal.x - center.x)
    var delta = goalAngle - base
    while (delta > math.Pi) delta -= 2.0 * math.Pi
    while (delta < -math.Pi) delta += 2.0 * math.Pi
    val step = math.max(-tangentStepRadians, math.min(tangentStepRadians, delta))
    val aim = base + step
    Pixel((center.x + radiusPx * math.cos(aim)).round.toInt, (center.y + radiusPx * math.sin(aim)).round.toInt)
  }

  /**
   * Segment blocked (pure pixels for the suite): the straight
   * road from the hull to its goal passes inside the keep-out
   * circle - only then does the slide own the frame; a clear
   * segment declines and the caller holds.
   */
  def segmentBlocked(own: Pixel, center: Pixel, radiusPx: Double, goal: Pixel): Boolean = {
    val vx = (goal.x - own.x).toDouble
    val vy = (goal.y - own.y).toDouble
    val wx = (center.x - own.x).toDouble
    val wy = (center.y - own.y).toDouble
    val len2 = vx * vx + vy * vy
    val t = if (len2 <= 0.0) 0.0 else math.max(0.0, math.min(1.0, (wx * vx + wy * vy) / len2))
    val px = own.x + t * vx
    val py = own.y + t * vy
    math.hypot(center.x - px, center.y - py) < radiusPx
  }

  /**
   * Ring slide (review fix): a blade whose goal stands past the
   * cannon walks ALONG the keep-out ring instead of holding face
   * to the gun forever - the tangent kernel re-radiused to the
   * keep-out edge (center distance carries both boxes). Only
   * while the straight road actually crosses the ring; a clear
   * segment declines and the caller holds.
   */
  private def slideAlongRing(unit: FriendlyUnitInfo, cannons: Seq[UnitInfo], centroid: Pixel, nearest: UnitInfo, keepOutEdgeTiles: Double): Boolean = {
    val goal = unit.agent.toAttack.filter(_.alive).map(_.pixel)
      .orElse(unit.agent.destinationFinal.pixel)
    val clusterRadiusPx = cannons.map(_.pixel.pixelDistance(centroid)).reduceOption(_ max _).getOrElse(0.0)
    val ringPx = circleRadiusPx(keepOutEdgeTiles, halfExtentPx(nearest), halfExtentPx(unit)) + clusterRadiusPx
    goal.exists(g =>
      centroid.pixelDistance(g) > ringPx &&
        segmentBlocked(unit.pixel, centroid, ringPx, g)) match {
      case false => false
      case true =>
        val slide = tangentPoint(unit.pixel, centroid, ringPx, goal.get)
        val dest = ?(slide.walkable, slide, slide.walkablePixel)
        unit.agent.decision.set(dest)
        Commander.move(unit)

        true
    }
  }

  /** Run (thin game seam): the nearest completed remembered cannon
    * within the latched ring owns the frame - prey at the blade's
    * feet dies first, deeper than the edge steps straight back
    * out to the ring, a goal past the gun slides along the ring,
    * otherwise the blade holds the ring (stillness eases out). */
  def run(unit: FriendlyUnitInfo): Boolean = {
    if (unit.flying) return false

    // Wound-scaled berth (owner order): the keep-out grows with
    // wounds - a bleeding blade gives the gun up to 2.5 more
    // tiles than a whole one (woundPercentBonus(0, 2.5)).
    val woundBonusTiles = unit.woundPercentBonus(0.0, woundBonusMaxTiles)
    val effKeepOut = effectiveKeepOut(woundBonusTiles)
    val cannons = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && isCompletedCannon(e)).toSeq
    val nearest = Maff.minBy(cannons)(unit.pixelDistanceEdge(_))
    nearest.filter(cannon =>
      avoidLatched(unit.id, unit.pixelDistanceEdge(cannon) * Maff.inv32, woundBonusTiles)).exists(cannon => {
      // Cluster-aware (review fix, BetaStar triple-cannon choke):
      // stepping or sliding around the NEAREST gun alone trades
      // one ring for its neighbor's - the step-out and the slide
      // both read the nearby cluster's centroid instead.
      val nearby = cannons.filter(c =>
        unit.pixelDistanceEdge(c) <= (releaseTiles + 7.0) * 32.0)
      val centroid = Pixel(
        nearby.map(_.pixel.x).sum / nearby.size,
        nearby.map(_.pixel.y).sum / nearby.size)
      val minEdgeTiles = nearby.map(unit.pixelDistanceEdge(_) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      // Prey at the feet dies from the ring too: a worker crossing
      // the blade's reach is a free kill the hull already owns.
      val prey = Maff.minBy(unit.matchups.targetsInRange.filter(t =>
        AliveEnemyTargets.isValidTarget(t) && unit.canAttack(t) && !isCompletedCannon(t)))(_.totalHealth)
      prey match {
        case Some(victim) =>
          unit.agent.toAttack = Some(victim)
          unit.agent.act("DarkTemplarCannonAvoid")
          Commander.attack(unit)

          true
        case None =>
          unit.agent.toAttack = None
          unit.agent.act("DarkTemplarCannonAvoid")
          if (insideKeepOut(minEdgeTiles, woundBonusTiles)) {
            val back = unit.pixel.project(centroid, -((effKeepOut - minEdgeTiles) + 0.3) * 32.0)
            val dest = ?(back.walkable, back, back.walkablePixel)
            unit.agent.decision.set(dest)
            Commander.move(unit)
          } else if (!slideAlongRing(unit, nearby, centroid, cannon, effKeepOut)) {
            // Stillness step-back (owner order): rooted at the
            // ring for two frames, ease a tenth tile further out
            // instead of breathing on the edge.
            if (stillEnough(unit.pixelDistanceCenter(unit.previousPixel(stillFrames)) * Maff.inv32)) {
              val back = unit.pixel.project(centroid, -stillStepTiles * 32.0)
              val dest = ?(back.walkable, back, back.walkablePixel)
              unit.agent.decision.set(dest)
              Commander.move(unit)
            } else Commander.hold(unit)
          }

          true
      }
    })
  }
}
