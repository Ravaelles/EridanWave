package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import Utilities.Latch

/**
 * Static-gun standoff for a hunting Dark Templar (no game access, owner
 * order): the hull approaches to the gun's current reach plus the
 * wound-scaled band and STOPS - a whole hull shaves the edge, a fully
 * wounded one stands further past it - instead of a fixed band that
 * fits Cannons and lies about everything else. Past the approach plus
 * the latch gap the hunt owns the frame again (Walk, attack, the brain's
 * own orders), so a verified-empty pixel never holds a blade. Inside
 * the band the hull holds its ground and keeps swiping whatever safe
 * prey stands in reach; only deeper than the inside edge (the gun's
 * reach plus a hair) does it nudge a tenth of a tile back to the edge
 * - the old two-tile stride plus the raid's escape flee made the hull
 * yo-yo in and out of the band frame after frame, donating every swing
 * to the walk (Photon Cannon traces, f13749-f13848). The band sits
 * deliberately inside long detector eyes (a Cannon sees eleven): a
 * real gun reveals the hull there, but detection alone never retreats
 * it - only shots landed or a punishing attacker near (the evade
 * kernel's gate) owns a real retreat, and that runs far. Latched
 * LoneMarch shape: enter sharp, release past the edge, so the hunt
 * cannot re-trigger on the edge without a real re-approach. Remembered
 * guns count here exactly like seen ones (the caller passes
 * likely-still-there statics, fog included): masonry behind fog of war
 * owns its ground until verified empty. Distances in tiles, pixels
 * only at the nudge and circle seams.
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
    * owns the frame again. Over a whole-hull Cannon the release sits
    * at 7.25 - the outer edge of the hold band. */
  def releaseTiles(gunRangeTiles: Double, woundBonusTiles: Double): Double =
    approachTiles(gunRangeTiles, woundBonusTiles) + latchGapTiles

  /** Inside edge past a gun's own reach, in tiles (owner order): the
    * gun's reach plus a hair plus the wound band - over a whole-hull
    * Cannon 7.10. Deeper than this the hull is inside the gun's
    * killing geometry and nudges back to the edge; between here and
    * the release it simply holds. */
  val insideEdgeTiles: Double = 0.10

  def insideTiles(gunRangeTiles: Double, woundBonusTiles: Double): Double =
    gunRangeTiles + insideEdgeTiles + woundBonusTiles

  /** One nudge directly away from the gun, in tiles (owner order): a
    * tenth of a tile - enough to step back over the edge line, never
    * enough to donate the hunt to a walk out and back in again. */
  val nudgeTiles: Double = 0.1

  /**
   * Hold (pure tiles for the suite): inside the release edge the hull
   * keeps its ground - attacks safe prey in reach, holds otherwise -
   * whatever its velocity or facing. Stopping is the whole point now:
   * the back-off stride it replaced is what fed the in-out loop.
   */
  def shouldHold(distTiles: Double, release: Double): Boolean =
    distTiles <= release

  /**
   * Nudge (pure tiles for the suite): deeper than the inside edge the
   * hull steps a tenth of a tile straight off the gun instead of
   * holding inside the reach it came to shave.
   */
  def shouldNudge(distTiles: Double, gunRangeTiles: Double, woundBonusTiles: Double): Boolean =
    distTiles <= insideTiles(gunRangeTiles, woundBonusTiles)

  def nudgeAway(from: Pixel, gun: Pixel): Pixel =
    from.project(gun, -nudgeTiles * 32.0)

  /**
   * Circle radius in pixels (pure numbers for the suite): the band
   * above is measured box-edge to box-edge, but the tangent slide
   * runs on centers - so the rim sits the approach distance past the
   * gun's own box plus the hull's box. Passing the bare edge tiles
   * as a center radius circled a full tile inside the gun's reach:
   * the "entered too close" Photon Cannon deaths.
   */
  def circleRadiusPx(approachTiles: Double, gunHalfPx: Double, ownHalfPx: Double): Double =
    approachTiles * 32.0 + gunHalfPx + ownHalfPx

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

  def standoffLatched(unitId: Int, distTiles: Double, release: Double): Boolean =
    standing(
      unitId,
      fires    = shouldHold(distTiles, release),
      releases = distTiles > release,
      initial  = shouldHold(distTiles, release))
}
