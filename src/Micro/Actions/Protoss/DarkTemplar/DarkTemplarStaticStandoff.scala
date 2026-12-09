package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import Utilities.Latch

/**
 * Static-gun standoff for a hunting Dark Templar (no game access, owner
 * order 2026-12-10: fixed band 7.25/7.35): a closing hull walks to
 * exactly 7.25 and stops - just outside a cannon's reach, on top of
 * its minerals - instead of cowering twelve tiles out from a memory
 * that may no longer even be a gun. Inside 7.25 it backs off the full
 * two-tile stride instead of shuffling in place; past 7.35 the hunt
 * owns the frame again (Walk, attack, the brain's own orders), so a
 * verified-empty pixel never holds a blade. The band sits deliberately
 * inside long detector eyes (a Cannon sees eleven): verification by
 * approach - a real gun reveals the hull and the evade legs own those
 * frames, a stale memory lets it straight through. Latched LoneMarch
 * shape: enter sharp, release past the edge, so the hunt cannot
 * re-trigger on the edge without a real re-approach. Distances in
 * tiles, pixels only at the stride seam.
 */
object DarkTemplarStaticStandoff {

  /** Approach limit, in tiles: a closing hull walks to exactly here
    * and stops - just outside a cannon's reach. */
  val approachTiles: Double = 7.25

  /** Release edge, in tiles: past this the hunt owns the frame again. */
  val releaseTiles: Double = 7.35

  /** One back-off stride directly away from the gun, in tiles: the full
    * two, never a shuffle - a hull that is too close leaves the band
    * outright instead of milling on its edge. */
  val stepTiles: Double = 2.0

  /**
   * Stop (pure flags for the suite): critically close and still closing
   * with the back turned to the hunt, not to the gun. A hull already
   * showing its back is leaving - stopping it would re-face the guns,
   * so the stride below owns that frame instead.
   */
  def shouldStop(distTiles: Double, approaching: Boolean, showingBack: Boolean): Boolean =
    approaching && ! showingBack && distTiles <= approachTiles

  /**
   * Stride (pure flags for the suite): the stop above owns its frames,
   * everything else inside the band backs off - stopped hulls, leaving
   * hulls, and close-but-not-critical approaches alike.
   */
  def shouldStep(distTiles: Double, approaching: Boolean, showingBack: Boolean): Boolean =
    ! shouldStop(distTiles, approaching, showingBack) && distTiles <= releaseTiles

  def stepAway(from: Pixel, gun: Pixel): Pixel =
    from.project(gun, -stepTiles * 32.0)

  private val standing = new Latch

  def reset(): Unit = { standing.reset() }

  def standoffLatched(unitId: Int, distTiles: Double, approaching: Boolean, showingBack: Boolean): Boolean =
    standing(
      unitId,
      fires    = shouldStop(distTiles, approaching, showingBack) || shouldStep(distTiles, approaching, showingBack),
      releases = distTiles > releaseTiles,
      initial  = shouldStop(distTiles, approaching, showingBack) || shouldStep(distTiles, approaching, showingBack))
}
