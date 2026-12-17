package Placement.Access

import Mathematics.Points.Tile
import org.scalatest.funsuite.AnyFunSuite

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

  test("the choke-pylon ban radius the exemption drops is four tiles") {
    // allowMainChokePylon drops exactly this (anchor, radius)
    // pair at the main choke - pin the radius here so the two
    // can never drift (SE-spawn cannon deadlock series).
    assert(Placement.Pylons.PylonPlacement.minimumChokeTiles == 4)
    assert(PlacementQuery.mainChokeClearTiles == 6)
  }

  test("clearing pylon case filters drops zone, near hall and hug, keeps other far bans") {
    // Owner order (SE-spawn choke deadlock): the supply cases
    // hard-scope default Pylon queries; the defense query
    // clears exactly those, nothing else.
    val query = new PlacementQuery()
    val anchor = Tile(10, 10)
    val other = Tile(20, 20)
    query.requireFar(anchor, 4)
    query.requireFar(other, 6)
    query.requirements.zone = Seq.empty
    query.requirements.nearTile = Some((anchor, 8))
    query.requirements.nearAdjacent = Seq(NearAdjacent(anchor, 4, 3, 10))
    query.preferences.labelYes = Seq(PlaceLabels.Supply)
    query.preferences.base = Seq(null.asInstanceOf[Information.Geography.Types.Base])
    query.clearPylonCaseFilters()
    assert(query.requirements.zone.isEmpty)
    assert(query.requirements.nearTile.isEmpty)
    assert(query.requirements.nearAdjacent.isEmpty)
    assert(query.preferences.labelYes.isEmpty)
    assert(query.preferences.base.isEmpty)
    assert(query.requirements.farTiles == Seq((anchor, 4), (other, 6)))
  }

  test("dropping one anchor keeps the same anchor at other radii") {
    val query = new PlacementQuery()
    val anchor = Tile(10, 10)
    val other = Tile(20, 20)
    query.requireFar(anchor, 6)
    query.requireFar(anchor, 4)
    query.requireFar(other, 6)
    query.requirements.dropFarAnchor(anchor, 6)
    assert(query.requirements.farTiles == Seq((anchor, 4), (other, 6)))
  }
}
