package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class DetectorSpreadSuite extends AnyFunSuite {

  test("the eye holds outside what can see it, mobile detectors only") {
    // Owner order: a fixed six-tile ring parks the eye revealed under
    // Overlord eyes (seven) while the escorts close in - the ring reads
    // the detector's own sight plus the margin instead. Static
    // detectors never read this ring: a cannon cannot chase, so the gun
    // legs own them and standing seen-but-out-of-range costs nothing.
    assert(DetectorSpread.detectorSightMarginTiles == 2.0)
    assert(DetectorSpread.detectorReleaseTiles == 2.0)
    assert(DetectorSpread.shouldYieldToDetector(distTiles = 8.9, detectorSightTiles = 7.0))
    assert( ! DetectorSpread.shouldYieldToDetector(distTiles = 9.0, detectorSightTiles = 7.0))
    assert(DetectorSpread.shouldYieldToDetector(distTiles = 10.9, detectorSightTiles = 9.0))
    assert( ! DetectorSpread.shouldYieldToDetector(distTiles = 11.0, detectorSightTiles = 9.0))
    assert(DetectorSpread.standOffReleaseTiles(7.0) == 11.0)
    assert(DetectorSpread.standOff(Pixel(0, 0), Pixel(96, 0), 9.0) == Pixel(-192, 0))
  }

  test("the standoff latch enters sharp and releases past both margins") {
    DetectorSpread.reset()
    assert(DetectorSpread.standOffLatched(1, 8.9, 7.0, detectorVisible = true))
    assert(DetectorSpread.standOffLatched(1, 9.1, 7.0, detectorVisible = true))
    assert(DetectorSpread.standOffLatched(1, 10.9, 7.0, detectorVisible = true))
    assert( ! DetectorSpread.standOffLatched(1, 11.1, 7.0, detectorVisible = true))
    assert( ! DetectorSpread.standOffLatched(1, 9.1, 7.0, detectorVisible = true))
  }

  test("a fresh eye only yields past the sharp edge") {
    DetectorSpread.reset()
    assert(DetectorSpread.standOffLatched(7, 4.9, 3.0, detectorVisible = true))
    assert( ! DetectorSpread.standOffLatched(8, 5.1, 3.0, detectorVisible = true))
  }

  test("vessels keep eleven tiles off, latched like the generic ring") {
    assert(DetectorSpread.shouldYieldToVessel(10.9))
    assert( ! DetectorSpread.shouldYieldToVessel(11.0))
    DetectorSpread.reset()
    assert(DetectorSpread.standOffVesselLatched(1, 10.9, detectorVisible = true))
    assert(DetectorSpread.standOffVesselLatched(1, 11.5, detectorVisible = true))
    assert(DetectorSpread.standOffVesselLatched(1, 12.9, detectorVisible = true))
    assert( ! DetectorSpread.standOffVesselLatched(1, 13.1, detectorVisible = true))
    assert( ! DetectorSpread.standOffVesselLatched(1, 11.5, detectorVisible = true))
  }

  test("a detected eye steps four off the gun centroid, landing past the line") {
    assert(DetectorSpread.shouldYieldToCentroid(3.9))
    assert( ! DetectorSpread.shouldYieldToCentroid(4.0))
    assert(DetectorSpread.stepOutFromCentroid(Pixel(0, 0), Pixel(96, 0)) == Pixel(-64, 0))
  }

  test("standoffs ignore detectors nobody can see") {
    // Owner order: an eye that backs off a ghost hangs back while
    // lurkers kill the pack - only a live detector owns the keep-off.
    DetectorSpread.reset()
    assert( ! DetectorSpread.standOffLatched(21, 8.9, 7.0, detectorVisible = false))
    assert( ! DetectorSpread.standOffLatched(21, 4.9, 3.0, detectorVisible = false))
    assert( ! DetectorSpread.standOffVesselLatched(22, 10.9, detectorVisible = false))
  }
}
