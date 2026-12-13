package Tactic.Squads.Decisions

/**
 * High Templar static keep-off (pure tiles, no game access): an HT that
 * walks inside a ground-hitting static defense's reach dies, so the
 * escort anchor and the spearhead push both bend outside it. The
 * committed cast keeps its own pixel - the cast owns that frame, never
 * this rule. Same shape as the air standoff (engage inside, release
 * past), without the latch: the push-out is idempotent, so no memory
 * is needed to hold the edge.
 */
object TemplarStaticKeepOff {

  /** Never close inside this, in tiles, of an enemy ground-hitting static. */
  val keepOutTiles: Double = 7.5

  /** Pushed destinations land past this, in tiles: entry plus one tile of release. */
  val releaseTiles: Double = 8.5

  /** Inside the keep-out the destination must bend out. */
  def insideKeepOut(distTiles: Double): Boolean =
    distTiles < keepOutTiles

  /**
   * Bend a destination out along the away ray (pure tiles): a point
   * inside the keep-out slides to the release band away from the gun;
   * a point already outside keeps its pixel instead of jittering.
   */
  def pushOut(destX: Double, destY: Double, gunX: Double, gunY: Double): (Double, Double) = {
    val dx = destX - gunX
    val dy = destY - gunY
    val dist = math.hypot(dx, dy)
    if (dist >= keepOutTiles || dist <= 0.0) return (destX, destY)

    val scale = releaseTiles / dist
    (gunX + dx * scale, gunY + dy * scale)
  }
}
