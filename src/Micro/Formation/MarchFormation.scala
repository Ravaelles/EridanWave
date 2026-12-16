package Micro.Formation

/**
 * March carrot geometry (owner order, march stutter fix): with no
 * enemy warrior nearby, the formation arc's rear-most slot must still
 * lead the marching centroid by at least four tiles, or hulls reach
 * their slots and stop while the next frame re-centers behind them.
 * The arc's center slot sits one tile behind the apex, and a path tile
 * center can lag the centroid by up to a tile: six tiles of apex step
 * cover both and leave the four-tile lead. Enemy-near marches, engage,
 * guard and disengage keep their existing pace.
 */
object MarchFormation {

  /** Minimum forward lead of every no-enemy march slot past the centroid, in tiles. */
  val leadTiles: Double = 4.0

  /** The arc's rear-most slot sits this far behind the apex, in tiles. */
  val arcBackTiles: Double = 1.0

  /** A path tile center can lag the centroid by this much, in tiles. */
  val tileSlackTiles: Double = 1.0

  /** Smallest apex step that keeps every no-enemy march slot four tiles ahead. */
  val minApexStepTiles: Int = Math.ceil(leadTiles + arcBackTiles + tileSlackTiles).toInt

  /** Forward lead of the rear-most slot for a given apex step, in tiles. */
  def slotLeadTiles(apexStepTiles: Int): Double =
    apexStepTiles.toDouble - arcBackTiles - tileSlackTiles

  /** Only a march with no visible enemy warrior nearby uses the carrot. */
  def carrotActive(style: FormationStyle, noFoeNearby: Boolean): Boolean =
    style == FormationStyleMarch && noFoeNearby

  /** Lift a short no-enemy march step to the carrot floor; otherwise keep the pace. */
  def apexStepTiles(paceStepTiles: Int, noFoeNearby: Boolean): Int =
    if (noFoeNearby) Math.max(paceStepTiles, minApexStepTiles) else paceStepTiles
}
