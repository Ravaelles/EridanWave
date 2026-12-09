package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class DarkTemplarStaticStandoffSuite extends AnyFunSuite {

  test("pins the fixed approach band") {
    // Owner order: approach to exactly 7.25, release past 7.35, back
    // off the full two tiles - no danger-relative margins anymore.
    assert(DarkTemplarStaticStandoff.approachTiles == 7.25)
    assert(DarkTemplarStaticStandoff.releaseTiles == 7.35)
    assert(DarkTemplarStaticStandoff.stepTiles == 2.0)
  }

  test("a closing hull inside the approach limit stops") {
    assert(DarkTemplarStaticStandoff.shouldStop(distTiles = 7.25, approaching = true, showingBack = false))
    assert(DarkTemplarStaticStandoff.shouldStop(distTiles = 0.0, approaching = true, showingBack = false))
  }

  test("a stopped, leaving or turned hull never stops") {
    assert( ! DarkTemplarStaticStandoff.shouldStop(distTiles = 7.25, approaching = false, showingBack = false))
    assert( ! DarkTemplarStaticStandoff.shouldStop(distTiles = 7.25, approaching = true, showingBack = true))
    assert( ! DarkTemplarStaticStandoff.shouldStop(distTiles = 7.26, approaching = true, showingBack = false))
  }

  test("the band backs off, never past a stop") {
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.35, approaching = true, showingBack = false))
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.35, approaching = false, showingBack = false))
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.26, approaching = false, showingBack = false))
    assert( ! DarkTemplarStaticStandoff.shouldStep(distTiles = 7.25, approaching = true, showingBack = false))
    assert( ! DarkTemplarStaticStandoff.shouldStep(distTiles = 7.36, approaching = false, showingBack = false))
  }

  test("the stride walks straight off the gun in full two-tile strides") {
    val stepped = DarkTemplarStaticStandoff.stepAway(Pixel(0, 0), Pixel(320, 0))
    assert(stepped.y == 0)
    assert(stepped.x < 0)
    assert(math.abs(Pixel(0, 0).pixelDistance(stepped) - 2.0 * 32.0) <= 1.0)
  }

  test("the latch enters sharp and releases past the edge") {
    DarkTemplarStaticStandoff.reset()
    assert(DarkTemplarStaticStandoff.standoffLatched(1, 7.3, approaching = true, showingBack = false))
    assert(DarkTemplarStaticStandoff.standoffLatched(1, 7.3, approaching = false, showingBack = false))
    assert( ! DarkTemplarStaticStandoff.standoffLatched(1, 7.4, approaching = false, showingBack = false))
    assert( ! DarkTemplarStaticStandoff.standoffLatched(1, 7.36, approaching = false, showingBack = false))
  }
}
