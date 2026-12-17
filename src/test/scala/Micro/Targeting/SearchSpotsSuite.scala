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
    // Filtered views misreport size: the reachable-spots view the
    // production caller passes can survive with fewer spots than its
    // size claims - assignment materializes before it counts.
    val all = Seq((1, 1), (2, 2), (3, 3))
    assert(SearchSpots.assign(Seq(1, 2), all.filter(_._1 > 2)) == Map(1 -> (3, 3), 2 -> (3, 3)))
    assert(SearchSpots.assign(Seq(1, 2), all.filter(_._1 > 9)).isEmpty)
    assert(SearchSpots.assign(Seq(1, 2, 3, 4), all.filter(_._1 > 1)) == Map(1 -> (2, 2), 2 -> (2, 2), 3 -> (3, 3), 4 -> (3, 3)))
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

  test("the sweep walks unexplored roads first, sixty-plus tiles second, settled ground last") {
    // Owner order (Drag_v_LingsUpg endgame): unseen ground first,
    // always - a close fog tile beats a far roam. With no unexplored
    // road left the sweep commits sixty-plus tiles out instead of
    // re-milling the same ground; reachable explored ground inside
    // sixty is the last resort, never nothing while a road exists.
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

  test("the region fallback walks someone else's ground, free regions first") {
    // Owner order (Drag_v_LingsUpg endgame): when fifty samples found
    // no road at all, the sweep walks a free (neutral) other region's
    // heart instead of standing - any other region if none is free,
    // never ours and never the hull's own, nearer hearts first.
    import SearchSpots.RegionHeart
    val here = RegionHeart(0.0, 0.0, isOurs = false, isMine = true, isFree = false)
    val home = RegionHeart(100.0, 0.0, isOurs = true, isMine = false, isFree = false)
    val freeNear = RegionHeart(320.0, 0.0, isOurs = false, isMine = false, isFree = true)
    val freeFar = RegionHeart(3000.0, 0.0, isOurs = false, isMine = false, isFree = true)
    val taken = RegionHeart(640.0, 0.0, isOurs = false, isMine = false, isFree = false)
    assert(SearchSpots.regionFallback(Seq(here, home, freeNear, freeFar, taken), 0.0, 0.0) == Some((320.0, 0.0)))
    assert(SearchSpots.regionFallback(Seq(here, home, taken), 0.0, 0.0) == Some((640.0, 0.0)))
    assert(SearchSpots.regionFallback(Seq(here, home), 0.0, 0.0).isEmpty)
    assert(SearchSpots.regionFallback(Seq.empty, 0.0, 0.0).isEmpty)
  }
}
