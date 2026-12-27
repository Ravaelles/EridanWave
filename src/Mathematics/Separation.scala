package Mathematics

import Mathematics.Points.Pixel

/**
 * Same-type separation (no game access; ported from f/step-a):
 * stacked hulls of one class eat the same shot together, so the
 * newer one slides out along the ray while the older holds its
 * ground. One rule for eyes and wings; the caller owns the radius.
 *
 * ONE metric (review fix B1): `distTiles` is CENTER-to-center
 * distance in tiles, and `awayFrom` lands the destination
 * `minTiles` + 16px overshoot center-to-center from the older
 * hull - gate and destination compose, so arriving satisfies
 * the gate instead of re-firing move-to-self forever (the old
 * edge-gate/center-dest mix left edge distance under the
 * minimum at the destination).
 */
object Separation {

  /** Another hull of our own type, already measured (center tiles). */
  final case class Neighbor(id: Int, pixel: Pixel, distTiles: Double)

  def shouldSpread(usId: Int, olderId: Int, distTiles: Double, minTiles: Double): Boolean =
    olderId < usId && distTiles < minTiles

  /** The nearest older hull, if any: only older neighbors count, the newer moves. */
  def partner(usId: Int, others: Seq[Neighbor]): Option[Neighbor] =
    Maff.minBy(others.filter(_.id < usId))(_.distTiles)

  /** Full separation along the ray from the older hull through us,
    * landing just past minTiles CENTER-to-center from the older
    * hull (half a tile of overshoot: integer pixel rounding must
    * never leave the destination a hair inside the gate, which
    * would re-fire the leg forever at the arrival pixel). */
  def awayFrom(us: Pixel, them: Pixel, minTiles: Double): Pixel =
    them.project(us, minTiles * 32.0 + 16.0)

  /**
   * Attack hold (pure flags for the suite): a hull that is shooting or
   * about to keeps its firing line instead of sliding off the ray - the
   * spread exists to dodge shared shots while repositioning, not to walk
   * a dueling wing out of its own kill.
   */
  def holdForAttack(hasTarget: Boolean, coolingDown: Boolean): Boolean =
    hasTarget || coolingDown
}
