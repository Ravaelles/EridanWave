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

  /** Approach limit past a gun's own reach, in tiles (owner order): the
    * gun's current reach plus the wound-scaled band - a whole hull walks
    * to exactly the edge, a fully wounded hull stops seven past it. */
  def approachTiles(gunRangeTiles: Double, woundBonusTiles: Double): Double =
    gunRangeTiles + woundBonusTiles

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

  private val standing = new Latch

  def reset(): Unit = { standing.reset() }

  def standoffLatched(unitId: Int, distTiles: Double, approaching: Boolean, showingBack: Boolean, approach: Double, release: Double): Boolean =
    standing(
      unitId,
      fires    = shouldStop(distTiles, approaching, showingBack, approach) || shouldStep(distTiles, approaching, showingBack, approach, release),
      releases = distTiles > release,
      initial  = shouldStop(distTiles, approaching, showingBack, approach) || shouldStep(distTiles, approaching, showingBack, approach, release))
}
