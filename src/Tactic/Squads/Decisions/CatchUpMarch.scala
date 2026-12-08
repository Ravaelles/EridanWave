package Tactic.Squads.Decisions

import Utilities.Latch

/**
 * Catch-up march (pure numbers, no game access): a unit trailing the
 * alpha centroid by more than five tiles to the enemy anchor is joining,
 * not leading - it marches straight at the squad goal instead of
 * rallying, slotting or dressing. The anchor is the nearest ground enemy
 * to the alpha, measured once per march; the unit reads its own distance
 * to the same pixel, so both sides compare against one point. Latched
 * LoneMarch shape: fires six tiles back, releases inside four, holds its
 * side in between - a breathing anchor must not flap the destination.
 * Clear-of-guns stays with ArmedCordon (visible guns only, its own 21/19
 * band): fogged memories never pin a reinforcement, and the composed
 * release inherits the cordon's band.
 */
object CatchUpMarch {

  /** Trail behind the alpha, in tiles, to the shared anchor: positive
    * means joining from behind. No anchor, no trail - negative
    * infinity never clears the margin. One home for the march gate and
    * the duel rejoin gate, so the two legs never disagree about who is
    * catching up: the latch below absorbs the vintage, the number stays
    * in one place. Types only, never game reads - the callers feed it.
    */
  def behindAlphaTiles(
    unit: ProxyBwapi.UnitInfo.FriendlyUnitInfo,
    anchor: Option[Mathematics.Points.Pixel],
    alphaTiles: Double): Double =
    anchor.map(a => unit.pixelDistanceCenter(a) * Mathematics.Maff.inv32 - alphaTiles).getOrElse(Double.NegativeInfinity)

  /** Trailing the alpha by this much (tiles), the unit is joining, not leading. */
  val behindMarginTiles: Double = 5.0

  /** Fires this far back, in tiles. */
  val behindEnterTiles: Double = 6.0

  /** Releases inside this, in tiles. */
  val behindExitTiles: Double = 4.0

  def shouldCatchUp(behindTiles: Double): Boolean =
    behindTiles > behindMarginTiles

  private val catchingUp = new Latch

  /**
   * Far-pack pull (owner order, ladder stragglers): past eight tiles
   * from the pack centroid a hull is joining, never leading - the
   * alpha anchor breathes with the fight (nearest-enemy changes move
   * it tiles per frame), while the centroid only walks. A 4/6 anchor
   * band flaps a straggler every few frames between AdvanceGate and
   * CatchUp; an 8/6 centroid pull with its own latch holds the frame
   * until the hull is home. Latched like the anchor band: fires past
   * eight, releases inside six, holds its side in between - a fresh
   * hull past eight joins at once instead of waiting out the walk-in.
   */
  val farCentroidEnterTiles: Double = 8.0

  /** Releases inside this, in tiles. */
  val farCentroidReleaseTiles: Double = 6.0

  private val catchingFar = new Latch

  def reset(): Unit = { catchingUp.reset(); catchingFar.reset() }

  def catchUp(unitId: Int, behindTiles: Double): Boolean =
    catchingUp(
      unitId,
      fires    = behindTiles > behindEnterTiles,
      releases = behindTiles < behindExitTiles,
      initial  = shouldCatchUp(behindTiles))

  def catchUpFar(unitId: Int, centroidTiles: Double): Boolean =
    catchingFar(
      unitId,
      fires    = centroidTiles > farCentroidEnterTiles,
      releases = centroidTiles < farCentroidReleaseTiles,
      initial  = centroidTiles > farCentroidEnterTiles)
}
