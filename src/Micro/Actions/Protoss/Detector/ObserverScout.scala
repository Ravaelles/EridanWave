package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel

/**
 * Observer forward scout (owner order, pure pixels): the eye belongs
 * ahead of the foremost cluster hull toward the enemy - babysitting the
 * pack buys no vision, and a parked eye finds nothing (Goon_v_DT
 * closure miss, Lings mop-up stall). Ten tiles past the foremost hull:
 * inside spotter-less gun reach the flee legs already claimed the frame,
 * so the post only stands on calm ones. Two tiles of hold: re-issuing
 * the post every frame it breathes across turns the scout into a
 * dither instead of a wider sight ring.
 */
object ObserverScout {

  /** Post distance past the foremost cluster hull, in tiles. */
  val scoutAheadTiles: Double = 10.0

  /** Hold band around the post, in tiles: inside it the eye watches, outside it steps. */
  val scoutHoldTiles: Double = 2.0

  def scoutAnchor(foremostPixel: Pixel, foePixel: Pixel): Pixel =
    foremostPixel.project(foePixel, scoutAheadTiles * 32.0)

  def holdsPost(distTiles: Double): Boolean =
    distTiles <= scoutHoldTiles
}
