package Placement.Access

import Mathematics.Points.Tile
import org.scalatest.funsuite.AnyFunSuite

// Adapted port from f/dropped-messy-2026: only the semantics this
// tree carries (main-choke clearance radius, far-ban accumulation).
// The old suite's clearPylonCaseFilters/dropFarAnchor pins are
// dropped - those helpers do not exist here; the pylon choke
// radius pin lives in PylonPlacementSuite.
class PlacementQuerySuite extends AnyFunSuite {

  test("the main choke stays six tiles clear of everything but walls") {
    assert(PlacementQuery.mainChokeClearTiles == 6)
  }

  test("keep-off anchors accumulate per choke") {
    val query = new PlacementQuery()
    val anchor = Tile(10, 10)
    query.requireFar(anchor, 4)
    query.requireFar(anchor, 5)
    assert(query.requirements.farTiles == Seq((anchor, 4), (anchor, 5)))
  }

  test("euclidean keep-offs accumulate and judge by true distance (owner order 2026-12-30)") {
    // Base-defense cannons stand at least 5.5 tiles apart: a
    // diagonal pair 5.83 tiles apart (5,3) passes, 5.0 flat fails.
    val query = new PlacementQuery()
    val anchor = Tile(10, 10)
    query.requireFarEuclidean(anchor, 5.5)
    assert(query.requirements.farEuclideanTiles == Seq((anchor, 5.5)))
    assert(PlacementQueryParameters.euclideanFarEnough(5.5, 5.5))
    assert(PlacementQueryParameters.euclideanFarEnough(5.83, 5.5))
    assert( ! PlacementQueryParameters.euclideanFarEnough(5.49, 5.5))
    assert( ! PlacementQueryParameters.euclideanFarEnough(5.0, 5.5))
  }
}
