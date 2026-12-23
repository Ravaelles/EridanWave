package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

// Ported from f/step-a (SearchSpotsSuite), trimmed to the kernels
// UmsSearch uses: rank/assign/tabu/preference/sweep/bust.
class SearchSpotsSuite extends AnyFunSuite {

  test("most recent enemy sighting leads, nearby sightings collapse") {
    val spots = SearchSpots.rank(
      Seq((10, 10, 100), (11, 11, 200), (60, 60, 150)),
      Map.empty)
    assert(spots == Seq((11, 11), (60, 60)))
  }

  test("a spot we looked at after the enemy sighting counts as checked") {
    val spots = SearchSpots.rank(
      Seq((10, 10, 100), (60, 60, 150)),
      Map((10, 10) -> 500))
    assert(spots == Seq((60, 60)))
  }

  test("a spot whose enemy sighting postdates our look re-arms itself") {
    val spots = SearchSpots.rank(
      Seq((10, 10, 900)),
      Map((10, 10) -> 500))
    assert(spots == Seq((10, 10)))
  }

  test("the sighting frame itself does not check the spot - a later look must") {
    // our vision of the tile at the sighting frame is the sighting
    // itself, not an empty check after it
    val spots = SearchSpots.rank(
      Seq((10, 10, 100)),
      Map((10, 10) -> 100))
    assert(spots == Seq((10, 10)))
  }

  test("the rank caps at two spots for the halves") {
    val spots = SearchSpots.rank(
      Seq((10, 10, 100), (40, 40, 200), (70, 70, 300)),
      Map.empty)
    assert(spots == Seq((70, 70), (40, 40)))
  }

  test("halves split by sorted id, first half to the first spot") {
    val assigned = SearchSpots.assign(Seq(30, 10, 40, 20), Seq((1, 1), (2, 2)))
    assert(assigned == Map(10 -> (1, 1), 20 -> (1, 1), 30 -> (2, 2), 40 -> (2, 2)))
  }

  test("one spot takes the whole pack, no spots assign nothing") {
    assert(SearchSpots.assign(Seq(1, 2), Seq((9, 9))) == Map(1 -> (9, 9), 2 -> (9, 9)))
    assert(SearchSpots.assign(Seq(1, 2), Seq.empty).isEmpty)
    val all = Seq((1, 1), (2, 2), (3, 3))
    assert(SearchSpots.assign(Seq(1, 2), all.filter(_._1 > 2)) == Map(1 -> (3, 3), 2 -> (3, 3)))
    assert(SearchSpots.assign(Seq(1, 2), all.filter(_._1 > 9)).isEmpty)
    assert(SearchSpots.assign(Seq(1, 2, 3, 4), all.filter(_._1 > 1)) == Map(1 -> (2, 2), 2 -> (2, 2), 3 -> (3, 3), 4 -> (3, 3)))
  }

  test("a lone hull takes the freshest spot, not the second half") {
    assert(SearchSpots.assign(Seq(7), Seq((1, 1), (2, 2))) == Map(7 -> (1, 1)))
  }

  test("tabu filters blocked tiles out of picks") {
    assert(SearchSpots.tabu(Seq((1, 1), (2, 2)), Set((1, 1))) == Seq((2, 2)))
    assert(SearchSpots.tabu(Seq((1, 1), (2, 2)), Set.empty) == Seq((1, 1), (2, 2)))
    assert(SearchSpots.tabu(Seq((1, 1)), Set((1, 1))).isEmpty)
  }

  test("roam preference leads with the assigned half, then the rest in order") {
    assert(SearchSpots.preference(Some((1, 1)), Seq((1, 1), (2, 2))) == Seq((1, 1), (2, 2)))
    assert(SearchSpots.preference(Some((2, 2)), Seq((1, 1), (2, 2))) == Seq((2, 2), (1, 1)))
    assert(SearchSpots.preference(None, Seq((1, 1), (2, 2))) == Seq((1, 1), (2, 2)))
    assert(SearchSpots.preference(Some((9, 9)), Seq((1, 1), (2, 2))) == Seq((9, 9), (1, 1), (2, 2)))
    assert(SearchSpots.preference(None, Seq.empty).isEmpty)
  }

  test("a visibly empty destination busts, however the memory reads") {
    assert(SearchSpots.bustTiles == 10.0)
    assert(SearchSpots.spotBusted(tileVisibleNow = true, enemiesNear = 0))
    assert( ! SearchSpots.spotBusted(tileVisibleNow = true, enemiesNear = 1))
    assert( ! SearchSpots.spotBusted(tileVisibleNow = false, enemiesNear = 0))
  }

  test("the sweep walks unexplored roads first, sixty-plus tiles second, settled ground last") {
    import SearchSpots.SweepSpot
    val nearFresh = SweepSpot(10, 10, explored = false, distTiles = 5.0, reachable = true)
    val farStale = SweepSpot(90, 10, explored = true, distTiles = 80.0, reachable = true)
    val nearStale = SweepSpot(11, 10, explored = true, distTiles = 1.0, reachable = true)
    val farUnreached = SweepSpot(90, 11, explored = false, distTiles = 80.0, reachable = false)
    assert(SearchSpots.sweepDistantTiles == 60.0)
    assert(SearchSpots.sweep(Seq(nearStale, farStale, nearFresh), 60.0) == Seq(nearFresh))
    assert(SearchSpots.sweep(Seq(nearFresh, farStale), 60.0) == Seq(nearFresh))
    assert(SearchSpots.sweep(Seq(nearStale, farStale), 60.0) == Seq(farStale))
    assert(SearchSpots.sweep(Seq(nearStale), 60.0) == Seq(nearStale))
    assert(SearchSpots.sweep(Seq(farUnreached), 60.0).isEmpty)
    assert(SearchSpots.sweep(Seq.empty, 60.0).isEmpty)
  }
}
