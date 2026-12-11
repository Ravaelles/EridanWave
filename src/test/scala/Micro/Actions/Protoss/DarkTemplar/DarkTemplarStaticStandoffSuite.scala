package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class DarkTemplarStaticStandoffSuite extends AnyFunSuite {

  // Cannon reach tiles, whole vs fully wounded hull: the band the
  // wiring below feeds from the gun's current range plus the wound
  // bonus, so the suite reads the same numbers the game does.
  private val range = 7.0
  private val whole = 0.0
  private val bloodied = 7.0

  test("pins the gun-relative band") {
    // Owner order: approach to the gun's current reach plus the wound
    // band, release a gap past it - a whole hull shaves a Cannon's
    // edge, a fully wounded one stands seven past it. No fixed band.
    assert(DarkTemplarStaticStandoff.latchGapTiles == 0.1)
    assert(DarkTemplarStaticStandoff.approachTiles(range, whole) == 7.0)
    assert(math.abs(DarkTemplarStaticStandoff.releaseTiles(range, whole) - 7.1) < 1e-9)
    assert(DarkTemplarStaticStandoff.approachTiles(range, bloodied) == 14.0)
    assert(math.abs(DarkTemplarStaticStandoff.releaseTiles(range, bloodied) - 14.1) < 1e-9)
  }

  test("a closing hull inside the approach limit stops") {
    val approach = DarkTemplarStaticStandoff.approachTiles(range, whole)
    assert(DarkTemplarStaticStandoff.shouldStop(distTiles = 7.0, approaching = true, showingBack = false, approach = approach))
    assert(DarkTemplarStaticStandoff.shouldStop(distTiles = 0.0, approaching = true, showingBack = false, approach = approach))
  }

  test("a stopped, leaving or turned hull never stops") {
    val approach = DarkTemplarStaticStandoff.approachTiles(range, whole)
    assert( ! DarkTemplarStaticStandoff.shouldStop(distTiles = 7.0, approaching = false, showingBack = false, approach = approach))
    assert( ! DarkTemplarStaticStandoff.shouldStop(distTiles = 7.0, approaching = true, showingBack = true, approach = approach))
    assert( ! DarkTemplarStaticStandoff.shouldStop(distTiles = 7.01, approaching = true, showingBack = false, approach = approach))
  }

  test("the band backs off, never past a stop") {
    val approach = DarkTemplarStaticStandoff.approachTiles(range, whole)
    val release = DarkTemplarStaticStandoff.releaseTiles(range, whole)
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.1, approaching = true, showingBack = false, approach = approach, release = release))
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.1, approaching = false, showingBack = false, approach = approach, release = release))
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.05, approaching = false, showingBack = false, approach = approach, release = release))
    assert( ! DarkTemplarStaticStandoff.shouldStep(distTiles = 7.0, approaching = true, showingBack = false, approach = approach, release = release))
    assert( ! DarkTemplarStaticStandoff.shouldStep(distTiles = 7.11, approaching = false, showingBack = false, approach = approach, release = release))
  }

  test("the stride walks straight off the gun in full two-tile strides") {
    val stepped = DarkTemplarStaticStandoff.stepAway(Pixel(0, 0), Pixel(320, 0))
    assert(stepped.y == 0)
    assert(stepped.x < 0)
    assert(math.abs(Pixel(0, 0).pixelDistance(stepped) - 2.0 * 32.0) <= 1.0)
  }

  test("the latch enters sharp and releases past the edge") {
    DarkTemplarStaticStandoff.reset()
    val approach = DarkTemplarStaticStandoff.approachTiles(range, whole)
    val release = DarkTemplarStaticStandoff.releaseTiles(range, whole)
    assert(DarkTemplarStaticStandoff.standoffLatched(1, 7.05, approaching = true, showingBack = false, approach = approach, release = release))
    assert(DarkTemplarStaticStandoff.standoffLatched(1, 7.05, approaching = false, showingBack = false, approach = approach, release = release))
    assert( ! DarkTemplarStaticStandoff.standoffLatched(1, 7.2, approaching = false, showingBack = false, approach = approach, release = release))
    assert( ! DarkTemplarStaticStandoff.standoffLatched(1, 7.11, approaching = false, showingBack = false, approach = approach, release = release))
  }
}
