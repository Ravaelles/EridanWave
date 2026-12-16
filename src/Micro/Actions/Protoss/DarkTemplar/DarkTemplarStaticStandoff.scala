package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import Utilities.Latch

/**
 * Static-gun standoff for a hunting Dark Templar (no game access, owner
 * order): the hull approaches to the gun's current reach plus the
 * wound-scaled band and stops - a whole hull shaves the edge, a fully
 * wounded one stands seven tiles past it - instead of a fixed band that
 * fits Cannons and lies about everything else. Past the approach plus
 * the latch gap the hunt owns the frame again (Walk, attack, the brain's
 * own orders), so a verified-empty pixel never holds a blade. Inside
 * the approach it backs off the full two-tile stride instead of
 * shuffling in place. The band sits deliberately inside long detector
 * eyes (a Cannon sees eleven): verification by approach - a real gun
 * reveals the hull and the evade legs own those frames, a stale memory
 * lets it straight through. Latched LoneMarch shape: enter sharp,
 * release past the edge, so the hunt cannot re-trigger on the edge
 * without a real re-approach. Distances in tiles, pixels only at the
 * stride seam.
 */
object DarkTemplarStaticStandoff {

  /** Latch gap past the approach limit, in tiles: enter sharp, release
    * past the edge, so the hunt cannot re-trigger on the edge without
    * a real re-approach. */
  val latchGapTiles: Double = 0.1

  /** Approach edge past a gun's own reach, in tiles (owner order):
    * the blade shaves a hair past the range edge - maximally
    * active against static guns, never inside their reach. */
  val approachEdgeTiles: Double = 0.15

  /** Approach limit past a gun's own reach, in tiles (owner order): the
    * gun's current reach plus the edge hair plus the (small) wound
    * band the caller feeds - blades stay close enough to punish
    * anything the gun covers. Over a Photon Cannon a whole hull
    * stops at 7.15, a fully wounded one at 7.45. */
  def approachTiles(gunRangeTiles: Double, woundBonusTiles: Double): Double =
    gunRangeTiles + approachEdgeTiles + woundBonusTiles

  /** Goal past the gun (pure tiles for the suite): the hunt's
    * business stands beyond the approach circle, so the blade
    * circles the gun instead of backing off it. */
  def beyondGun(goalDistTiles: Double, approachTiles: Double): Boolean =
    goalDistTiles > approachTiles

  /** Release edge past the approach limit, in tiles: past this the hunt
    * owns the frame again. */
  def releaseTiles(gunRangeTiles: Double, woundBonusTiles: Double): Double =
    approachTiles(gunRangeTiles, woundBonusTiles) + latchGapTiles

  /** One back-off stride directly away from the gun, in tiles: the full
    * two, never a shuffle - a hull that is too close leaves the band
    * outright instead of milling on its edge. */
  val stepTiles: Double = 2.0

  /**
   * Stop (pure flags for the suite): critically close and still closing
   * with the back turned to the hunt, not to the gun. A hull already
   * showing its back is leaving - stopping it would re-face the guns,
   * so the stride below owns that frame instead. The approach limit is
   * the gun's own reach plus the wound band, passed in by the caller.
   */
  def shouldStop(distTiles: Double, approaching: Boolean, showingBack: Boolean, approach: Double): Boolean =
    approaching && ! showingBack && distTiles <= approach

  /**
   * Stride (pure flags for the suite): the stop above owns its frames,
   * everything else inside the band backs off - stopped hulls, leaving
   * hulls, and close-but-not-critical approaches alike.
   */
  def shouldStep(distTiles: Double, approaching: Boolean, showingBack: Boolean, approach: Double, release: Double): Boolean =
    ! shouldStop(distTiles, approaching, showingBack, approach) && distTiles <= release

  def stepAway(from: Pixel, gun: Pixel): Pixel =
    from.project(gun, -stepTiles * 32.0)

  /** Tangent slide step, in radians (owner order): how far along
    * the approach circle one slide aims - small on purpose, so
    * re-aiming every frame drifts around the gun instead of
    * switching sides across the diameter. */
  val tangentStepRadians: Double = 0.35

  /**
   * Tangent point (pure pixels for the suite, owner order): the
   * point ON the gun's approach circle one slide ahead when the
   * goal stands past the gun - moving parallel along the circle
   * walks around the cannon instead of into it. The aim rotates
   * from the hull's own angle toward the goal's angle by at most
   * one slide step, so re-aiming every frame advances around the
   * circle on the goal side and never chords through the middle
   * (a far-side tangent aim does exactly that - reviewed out).
   * The same step serves inside the circle: the slide spirals
   * out along the rim instead of aiming across the center.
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
   * road from the hull to its goal passes inside the approach
   * circle - only then does the slide own the frame; a clear
   * segment walks straight, tangent or not.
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

  private val standing = new Latch

  def reset(): Unit = { standing.reset() }

  def standoffLatched(unitId: Int, distTiles: Double, approaching: Boolean, showingBack: Boolean, approach: Double, release: Double): Boolean =
    standing(
      unitId,
      fires    = shouldStop(distTiles, approaching, showingBack, approach) || shouldStep(distTiles, approaching, showingBack, approach, release),
      releases = distTiles > release,
      initial  = shouldStop(distTiles, approaching, showingBack, approach) || shouldStep(distTiles, approaching, showingBack, approach, release))
}
