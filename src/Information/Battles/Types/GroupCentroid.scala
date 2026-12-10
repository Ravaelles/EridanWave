package Information.Battles.Types

import Mathematics.Points.Pixel
import Mathematics.Maff
import ProxyBwapi.UnitInfo.UnitInfo

object GroupCentroid {

  /** Anchor refresh, in frames (owner order): the pack re-elects its
    * central hull at most this often - between elections it maneuvers
    * around the same hull instead of chasing a jittering mean. */
  val medianAnchorFrames: Int = 30

  /**
   * Median hull (pure pixels for the suite): the unit nearest the
   * marginal median position. The median ignores outliers a mean
   * would chase - a vanguard sprinting ahead never drags the pack's
   * heart after itself. Ties break toward the lower id so the pick
   * is deterministic frame to frame.
   */
  def medianAnchor(idsPixels: Vector[(Int, Pixel)]): Option[Int] =
    if (idsPixels.isEmpty) None
    else {
      val xs = idsPixels.map(_._2.x).sorted
      val ys = idsPixels.map(_._2.y).sorted
      val mid = Pixel(xs((xs.size - 1) / 2), ys((ys.size - 1) / 2))
      Some(idsPixels.minBy { case (id, p) => (p.pixelDistanceSquared(mid), id) }._1)
    }

  /**
   * Re-election due (pure frames for the suite): the pack holds its
   * anchor hull until this many frames pass - then it re-elects.
   * A hull elected this frame never re-elects the next one.
   */
  def anchorDue(framesSinceElection: Int): Boolean =
    framesSinceElection >= medianAnchorFrames

  def air(units: Iterable[UnitInfo], extract: UnitInfo => Pixel): Pixel = Maff.centroid(units.view.map(extract))
  def ground(units: Iterable[UnitInfo], extract: UnitInfo => Pixel): Pixel = {
    val groundedUnits = Maff.orElse(units.view.filterNot(_.airborne), units.view.filterNot(_.flying))
    if (groundedUnits.isEmpty) return air(units, extract).walkablePixel

    val center = Maff.centroid(groundedUnits.map(extract))
    groundedUnits.map(extract).minBy(_.pixelDistanceSquared(center)).walkablePixel
  }
}

