package Placement.Pylons

import Placement.Access.PlacementQueryParameters
import org.scalatest.funsuite.AnyFunSuite

class PylonPlacementSuite extends AnyFunSuite {

  test("pylons keep four tiles from every choke center") {
    assert(PylonPlacement.minimumChokeTiles == 4)
    assert( ! PylonPlacement.farFromChoke(distanceTiles = 3))
    assert(PylonPlacement.farFromChoke(distanceTiles = 4))
    assert(PylonPlacement.farFromChoke(distanceTiles = 12))
  }

  test("farEnough is the shared keep-off boundary") {
    assert( ! PlacementQueryParameters.farEnough(distanceTiles = 5, minimumTiles = 6))
    assert(PlacementQueryParameters.farEnough(distanceTiles = 6, minimumTiles = 6))
    assert(PlacementQueryParameters.farEnough(distanceTiles = 7, minimumTiles = 6))
  }
}
