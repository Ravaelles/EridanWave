package Placement.Pylons

import Lifecycle.With
import Placement.Access.{PlacementQuery, PlacementQueryParameters}

/**
 * Pylon choke clearance (ported from f/step-a PylonPlacement,
 * choke part only): every choke center on the map bans its
 * four-tile Chebyshev disc for base Pylons, so a Supply Pylon
 * never sits in the pass where Zealots must defend it and our
 * own army cannot walk out past it. Plain default Pylon queries
 * inherit this ban (including proxy/cannon-rush pylons built as
 * plain PlacementQuery(Pylon)); Wall-labeled queries dodge it at
 * accept time. The First/Second/Supply case system
 * and natural-hug rules from f/step-a are deliberately not
 * ported here - choke clearance is the reported failure.
 */
object PylonPlacement {

  /** Nearest Pylon origin stays this far from any choke center, in tiles. */
  val minimumChokeTiles: Int = 4

  def farFromChoke(distanceTiles: Int): Boolean =
    PlacementQueryParameters.farEnough(distanceTiles, minimumChokeTiles)

  def keepOffChokes(query: PlacementQuery): Unit = {
    With.geography.metros.view
      .flatMap(_.exits)
      .map(_.pixelCenter.walkableTile)
      .foreach(choke => query.requireFar(choke, minimumChokeTiles))
  }
}
