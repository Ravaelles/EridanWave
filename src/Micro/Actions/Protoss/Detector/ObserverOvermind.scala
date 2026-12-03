package Micro.Actions.Protoss.Detector

import Mathematics.Points.{Pixel, Tile}

/**
 * Observer overmind (pure numbers for the suite): the endgame eye
 * stops babysitting and goes looking - last-seen enemy ground first,
 * then a roam tile when the trail runs out or checks out. Frames of
 * hold on arrival would park the eye on a verified ghost, so arrival
 * releases the spot and the next frame re-picks instead.
 */
object ObserverOvermind {

  /** Maxed-army bar, in supply: past this with no building position the
    * eye goes looking even while bodies are still tracked. */
  val overmindSupply: Int = 150

  /** Arrival band, in tiles: this close the eye's own vision covers
    * the spot, so it counts as checked. */
  val arriveTiles: Double = 3.0

  /**
   * Overmind trigger (pure flags for the suite): UMS eyes only, with no
   * known enemies - nobody visible and no live tracks, only ghosts or
   * nothing. Remembered-but-unseen bodies do not count: the eye cannot
   * follow what it cannot see, so it goes looking instead. A maxed army
   * with no building position sends the eye anyway.
   */
  def oversees(
    umsMode: Boolean,
    isObserver: Boolean,
    hasKnownEnemies: Boolean,
    supplyUsed: Int,
    hasBuildingPosition: Boolean): Boolean =
    umsMode && isObserver && (! hasKnownEnemies || (supplyUsed > overmindSupply && ! hasBuildingPosition))

  /** Arrived (pure tiles for the suite): close enough to look. */
  def arrived(distTiles: Double): Boolean =
    distTiles <= arriveTiles

  /** Last-seen pick (pure tiles for the suite): the freshest trail. */
  def lastSeen(spots: Seq[(Int, Int, Int)]): Option[(Int, Int)] =
    spots.sortBy(-_._3).headOption.map(s => (s._1, s._2))

  /** Roam pick (pure tiles for the suite): any map tile, fliers welcome. */
  def roamTile(randX: Double, randY: Double, mapTilesW: Int, mapTilesH: Int): Tile =
    Tile(
      Math.min(mapTilesW - 1, Math.max(0, (randX * mapTilesW).toInt)),
      Math.min(mapTilesH - 1, Math.max(0, (randY * mapTilesH).toInt)))
}
