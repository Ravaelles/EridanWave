package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BeDetectorSuite extends AnyFunSuite {

  test("fast hunters turn a seen eye: detector inside eleven, hunter inside twenty") {
    // EriWave2 fleeFastHunters gate: the eye must actually be SEEN
    // (a detector within 11 tiles) for the hunter warning to count -
    // an unseen eye does not donate its scout post to every passerby.
    assert(BeDetector.hunterFleeDetectorTiles == 11.0)
    assert(BeDetector.hunterFleeThreatTiles == 20.0)
    assert(BeDetector.shouldFleeHunters(detectorTiles = 11.0, hunterTiles = 20.0))
    assert(BeDetector.shouldFleeHunters(detectorTiles = 2.0, hunterTiles = 2.0))
    assert( ! BeDetector.shouldFleeHunters(detectorTiles = 11.1, hunterTiles = 2.0))
    assert( ! BeDetector.shouldFleeHunters(detectorTiles = 2.0, hunterTiles = 20.1))
    assert( ! BeDetector.shouldFleeHunters(detectorTiles = 2.0, hunterTiles = 2.0, detectorVisible = false))
  }

  test("observer standoff needs an anti-air gun inside ten tiles") {
    // Owner order 2026-12-26: with no enemy anti-air weapon within
    // ten tiles the mobile-detector standoff never claims the eye.
    assert(BeDetector.standoffAntiAirTiles == 10.0)
    assert(BeDetector.antiAirNearApplies(nearestAntiAirTiles = 10.0))
    assert(BeDetector.antiAirNearApplies(nearestAntiAirTiles = 0.0))
    assert( ! BeDetector.antiAirNearApplies(nearestAntiAirTiles = 10.1))
    assert( ! BeDetector.antiAirNearApplies(nearestAntiAirTiles = Double.PositiveInfinity))
  }

  test("scout post sits ten past the foremost hull, leashed to seven of the pack centroid vs Zerg") {
    val foremost = Pixel(0, 0)
    val foeCentroid = Pixel(3200, 0)
    val packCentroid = Pixel(0, 0)
    // non-Zerg: full ten-tile post toward the foe centroid
    assert(BeDetector.scoutPost(foremost, foeCentroid, packCentroid, vsZerg = false) == Pixel(320, 0))
    // vs Zerg: clamped to seven tiles from the pack centroid
    assert(BeDetector.scoutPost(foremost, foeCentroid, packCentroid, vsZerg = true) == Pixel(224, 0))
    // post already inside the leash (pack centroid near it): unclamped
    assert(BeDetector.scoutPost(foremost, foeCentroid, Pixel(300, 0), vsZerg = true) == Pixel(320, 0))
  }

  test("templar watch follows inside twenty ground tiles, releases past twenty-six") {
    assert(BeDetector.templarFollowTiles == 20.0)
    assert(BeDetector.templarReleaseTiles == 26.0)
    assert(BeDetector.templarInRange(distTiles = 20.0))
    assert( ! BeDetector.templarInRange(distTiles = 20.1))
    assert(BeDetector.templarReleased(distTiles = 26.1))
    assert( ! BeDetector.templarReleased(distTiles = 26.0))
  }

  test("eyes spread at fifteen tiles - stacked eyes die together") {
    assert(BeDetector.spreadMinTiles == 15.0)
  }

  test("overmind trigger: no known enemies, or maxed with no building position") {
    assert(BeDetector.overmindSupply == 150)
    assert(BeDetector.oversees(isObserver = true, hasKnownEnemies = false, supplyUsed200 = 0, hasBuildingPosition = false))
    assert(BeDetector.oversees(isObserver = true, hasKnownEnemies = false, supplyUsed200 = 200, hasBuildingPosition = true))
    assert(BeDetector.oversees(isObserver = true, hasKnownEnemies = true, supplyUsed200 = 151, hasBuildingPosition = false))
    assert( ! BeDetector.oversees(isObserver = true, hasKnownEnemies = true, supplyUsed200 = 150, hasBuildingPosition = false))
    assert( ! BeDetector.oversees(isObserver = true, hasKnownEnemies = true, supplyUsed200 = 200, hasBuildingPosition = true))
    assert( ! BeDetector.oversees(isObserver = false, hasKnownEnemies = false, supplyUsed200 = 0, hasBuildingPosition = false))
  }

  test("overmind arrival releases the spot so the next frame re-picks") {
    assert(BeDetector.arriveTiles == 3.0)
    assert(BeDetector.arrived(distTiles = 3.0))
    assert( ! BeDetector.arrived(distTiles = 3.1))
  }

  test("overmind picks the freshest trail, else a roam tile in bounds") {
    assert(BeDetector.lastSeenSpot(Seq((10, 10, 100), (20, 20, 500), (30, 30, 300))).contains((20, 20)))
    assert(BeDetector.lastSeenSpot(Seq.empty).isEmpty)
    assert(BeDetector.roamTile(randX = 0.5, randY = 0.25, mapTilesW = 128, mapTilesH = 96) == Mathematics.Points.Tile(64, 24))
    assert(BeDetector.roamTile(randX = 1.0, randY = 1.0, mapTilesW = 128, mapTilesH = 96) == Mathematics.Points.Tile(127, 95))
  }

  test("scout tail picks the nearest UNEXPLORED scout tile, none when the squad wrote none") {
    // Review fix: the tail used to pick the nearest tile regardless
    // of explored state - the eye arrived, the tile under it turned
    // explored, and it parked there forever instead of sweeping.
    // (Pixel, explored) pairs feed the pure kernel; all-explored
    // falls back to nearest overall.
    val near = Mathematics.Points.Pixel(64, 96)
    val mid = Mathematics.Points.Pixel(640, 640)
    val far = Mathematics.Points.Pixel(960, 1280)
    assert(BeDetector.nearestScoutPixel(Mathematics.Points.Pixel(0, 0), Seq((far, false), (near, true), (mid, false))).contains(mid))
    assert(BeDetector.nearestScoutPixel(Mathematics.Points.Pixel(0, 0), Seq((far, true), (near, true))).contains(near))
    assert(BeDetector.nearestScoutPixel(Mathematics.Points.Pixel(0, 0), Seq.empty).isEmpty)
  }

  test("the eye holds post inside two tiles instead of re-issuing") {
    assert(BeDetector.postHoldTiles == 2.0)
    assert(BeDetector.holdsPost(distTiles = 2.0))
    assert(BeDetector.holdsPost(distTiles = 0.0))
    assert( ! BeDetector.holdsPost(distTiles = 2.1))
  }
}
