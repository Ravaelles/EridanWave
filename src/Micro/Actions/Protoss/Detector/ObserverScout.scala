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

  /** Leash radius around the pack centroid, in tiles (owner order, vs Zerg):
    * Scourge and Mutalisks punish a stray eye, so against Zerg the post
    * never leaves this ring - the eye watches with the pack it protects,
    * never from past the guns that would answer it. */
  val leashTiles: Double = 7.0

  def beyondLeash(distTiles: Double): Boolean =
    distTiles > leashTiles

  /** Leashed post (pure pixels): the anchor pulled back onto the leash
    * ring when it strays past it, untouched inside - the ring is the
    * farthest the eye may stand from its pack, never a new post. */
  def leashAnchor(anchor: Pixel, centroid: Pixel): Pixel =
    if (anchor.pixelDistance(centroid) <= leashTiles * 32.0) anchor
    else centroid.project(anchor, leashTiles * 32.0)

  def scoutAnchor(foremostPixel: Pixel, foePixel: Pixel): Pixel =
    foremostPixel.project(foePixel, scoutAheadTiles * 32.0)

  def holdsPost(distTiles: Double): Boolean =
    distTiles <= scoutHoldTiles
}
