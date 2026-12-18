package Micro.Actions.Protoss.Detector

import Utilities.Latch

/**
 * Observer Templar follow (no game access): the senior eye sticks to the
 * enemy Dark Templar nearest ANY of our bases instead of spreading or
 * scouting while a blade works a mineral line. Entry at twenty ground
 * tiles from the nearest base, release six tiles further out, per eye,
 * so the edge cannot flap the coverage. Survival still outranks the
 * follow: the flee steps run first and claim guns before this step is
 * even asked.
 */
object ObserverTemplarFollow {

  /** Follow a Templar this close to any of our bases, ground tiles. */
  val followTiles: Double = 20.0

  /** Release the follow past this distance, in ground tiles. */
  val releaseTiles: Double = 26.0

  def inFollowRange(distTiles: Double): Boolean =
    distTiles <= followTiles

  def released(distTiles: Double): Boolean =
    distTiles > releaseTiles

  private val following = new Latch

  def followLatched(eyeId: Int, distTiles: Double): Boolean =
    following(
      eyeId,
      fires    = inFollowRange(distTiles),
      releases = released(distTiles),
      initial  = inFollowRange(distTiles))
}
