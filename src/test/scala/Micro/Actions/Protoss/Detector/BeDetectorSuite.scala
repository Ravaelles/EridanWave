package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BeDetectorSuite extends AnyFunSuite {

  test("static-gun keep-off latches at eight tiles and releases at twelve") {
    assert(BeDetector.gunKeepOffTiles == 8.0)
    assert(BeDetector.gunReleaseTiles == 12.0)
    assert(BeDetector.gunFires(distTiles = 7.9))
    assert(BeDetector.gunFires(distTiles = 0.0))
    assert( ! BeDetector.gunFires(distTiles = 8.0))
    assert(BeDetector.gunReleases(distTiles = 12.0))
    assert( ! BeDetector.gunReleases(distTiles = 11.9))
  }

  test("fast hunters inside eleven tiles turn the eye") {
    assert(BeDetector.hunterFleeTiles == 11.0)
    assert(BeDetector.hunterFleeApplies(distTiles = 11.0))
    assert(BeDetector.hunterFleeApplies(distTiles = 2.0))
    assert( ! BeDetector.hunterFleeApplies(distTiles = 11.1))
  }

  test("hunter flee latch releases at sixteen tiles (band, not edge)") {
    assert(BeDetector.hunterReleaseTiles == 16.0)
    assert(BeDetector.hunterReleases(distTiles = 16.0))
    assert( ! BeDetector.hunterReleases(distTiles = 15.9))
  }

  test("escort claims only with a friendly warrior within twelve tiles") {
    assert(BeDetector.escortTiles == 12.0)
    assert(BeDetector.escortApplies(nearestWarriorTiles = 12.0))
    assert(BeDetector.escortApplies(nearestWarriorTiles = 0.0))
    assert( ! BeDetector.escortApplies(nearestWarriorTiles = 12.1))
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

  test("detector standoff yields inside sight plus margin, releases past both") {
    assert(BeDetector.detectorSightMarginTiles == 2.0)
    assert(BeDetector.shouldYieldToDetector(distTiles = 8.9, detectorSightTiles = 7.0))
    assert( ! BeDetector.shouldYieldToDetector(distTiles = 9.0, detectorSightTiles = 7.0))
    assert(BeDetector.standOffReleaseTiles(detectorSightTiles = 7.0) == 11.0)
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

  test("the eye holds post inside two tiles instead of re-issuing") {
    assert(BeDetector.postHoldTiles == 2.0)
    assert(BeDetector.holdsPost(distTiles = 2.0))
    assert(BeDetector.holdsPost(distTiles = 0.0))
    assert( ! BeDetector.holdsPost(distTiles = 2.1))
  }
}
