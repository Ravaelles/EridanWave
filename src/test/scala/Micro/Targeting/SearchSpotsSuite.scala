package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class SearchSpotsSuite extends AnyFunSuite {

  test("most recent enemy sighting leads, nearby sightings collapse") {
    val spots = SearchSpots.rank(
      Seq((10, 10, 100), (11, 11, 200), (60, 60, 150)),
      Map.empty,
      nowFrame = 1000)
    assert(spots == Seq((11, 11), (60, 60)))
  }

  test("a spot we looked at after the enemy sighting counts as checked") {
    val spots = SearchSpots.rank(
      Seq((10, 10, 100), (60, 60, 150)),
      Map((10, 10) -> 500),
      nowFrame = 1000)
    assert(spots == Seq((60, 60)))
  }

  test("a spot whose enemy sighting postdates our look re-arms itself") {
    val spots = SearchSpots.rank(
      Seq((10, 10, 900)),
      Map((10, 10) -> 500),
      nowFrame = 1000)
    assert(spots == Seq((10, 10)))
  }

  test("the rank caps at two spots for the halves") {
    val spots = SearchSpots.rank(
      Seq((10, 10, 100), (40, 40, 200), (70, 70, 300)),
      Map.empty,
      nowFrame = 1000)
    assert(spots == Seq((70, 70), (40, 40)))
  }

  test("halves split by sorted id, first half to the first spot") {
    val assigned = SearchSpots.assign(Seq(30, 10, 40, 20), Seq((1, 1), (2, 2)))
    assert(assigned == Map(10 -> (1, 1), 20 -> (1, 1), 30 -> (2, 2), 40 -> (2, 2)))
  }

  test("one spot takes the whole pack, no spots assign nothing") {
    assert(SearchSpots.assign(Seq(1, 2), Seq((9, 9))) == Map(1 -> (9, 9), 2 -> (9, 9)))
    assert(SearchSpots.assign(Seq(1, 2), Seq.empty).isEmpty)
  }

  test("roam sweeps stalest ground first, clustered") {
    val roam = SearchSpots.roam(Seq((5, 5, 9000), (6, 6, 8000), (90, 90, 7000)))
    assert(roam == Seq((5, 5), (90, 90)))
  }

  test("roam preference leads with the assigned half, then the rest in order") {
    assert(SearchSpots.preference(Some((1, 1)), Seq((1, 1), (2, 2))) == Seq((1, 1), (2, 2)))
    assert(SearchSpots.preference(Some((2, 2)), Seq((1, 1), (2, 2))) == Seq((2, 2), (1, 1)))
    assert(SearchSpots.preference(None, Seq((1, 1), (2, 2))) == Seq((1, 1), (2, 2)))
    assert(SearchSpots.preference(Some((9, 9)), Seq((1, 1), (2, 2))) == Seq((9, 9), (1, 1), (2, 2)))
    assert(SearchSpots.preference(None, Seq.empty).isEmpty)
  }

  test("scout tiles need a road, fliers excepted") {
    assert(SearchSpots.scoutTileReachable(isFlying = true, pathExists = false))
    assert(SearchSpots.scoutTileReachable(isFlying = false, pathExists = true))
    assert( ! SearchSpots.scoutTileReachable(isFlying = false, pathExists = false))
  }

  test("checked tiles stay out of rank and roam until the window lapses") {
    assert(SearchSpots.tabu(Seq((1, 1), (2, 2)), Set((1, 1))) == Seq((2, 2)))
    assert(SearchSpots.tabu(Seq((1, 1), (2, 2)), Set.empty) == Seq((1, 1), (2, 2)))
    assert(SearchSpots.tabu(Seq((1, 1)), Set((1, 1))).isEmpty)
  }

  test("a visibly empty destination busts, however the memory reads") {
    assert(SearchSpots.bustTiles == 10.0)
    assert(SearchSpots.spotBusted(tileVisibleNow = true, enemiesNear = 0))
    assert( ! SearchSpots.spotBusted(tileVisibleNow = true, enemiesNear = 1))
    assert( ! SearchSpots.spotBusted(tileVisibleNow = false, enemiesNear = 0))
  }

  test("the far sweep commits thirty-plus tiles out, falling back where nothing far qualifies") {
    // Owner order (Drag_v_LingsUpg endgame): re-picking nearby just
    // re-mills the same ground while real trails wait across the map.
    // Tile centers read +15px, like the production Tile.center.
    val near = (10, 10)
    val far = (50, 10)
    val from = (10.0 * 32.0 + 15.0, 10.0 * 32.0 + 15.0)
    assert(SearchSpots.far(Seq(near, far), from._1, from._2, 30.0) == Seq(far))
    assert(SearchSpots.far(Seq(far, near), from._1, from._2, 30.0) == Seq(far))
    assert(SearchSpots.far(Seq(near), from._1, from._2, 30.0) == Seq(near))
    assert(SearchSpots.far(Seq.empty, from._1, from._2, 30.0).isEmpty)
    assert(SearchSpots.far(Seq(near, far), from._1, from._2, 100.0) == Seq(near, far))
  }
}
