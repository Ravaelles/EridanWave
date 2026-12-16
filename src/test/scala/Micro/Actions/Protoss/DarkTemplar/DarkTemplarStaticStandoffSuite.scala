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
    // Owner order: approach to the gun's current reach plus a
    // hair past it (7.15 over a Cannon) plus the wound band -
    // blades stay maximally active against static guns now, and
    // the wound term is the caller's small bonus, not seven.
    assert(DarkTemplarStaticStandoff.latchGapTiles == 0.1)
    assert(DarkTemplarStaticStandoff.approachEdgeTiles == 0.15)
    assert(math.abs(DarkTemplarStaticStandoff.approachTiles(range, whole) - 7.15) < 1e-9)
    assert(math.abs(DarkTemplarStaticStandoff.releaseTiles(range, whole) - 7.25) < 1e-9)
    assert(math.abs(DarkTemplarStaticStandoff.approachTiles(range, bloodied) - 14.15) < 1e-9)
    assert(math.abs(DarkTemplarStaticStandoff.releaseTiles(range, bloodied) - 14.25) < 1e-9)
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
    assert( ! DarkTemplarStaticStandoff.shouldStop(distTiles = 7.16, approaching = true, showingBack = false, approach = approach))
  }

  test("the band backs off, never past a stop") {
    val approach = DarkTemplarStaticStandoff.approachTiles(range, whole)
    val release = DarkTemplarStaticStandoff.releaseTiles(range, whole)
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.2, approaching = true, showingBack = false, approach = approach, release = release))
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.2, approaching = false, showingBack = false, approach = approach, release = release))
    assert(DarkTemplarStaticStandoff.shouldStep(distTiles = 7.18, approaching = false, showingBack = false, approach = approach, release = release))
    assert( ! DarkTemplarStaticStandoff.shouldStep(distTiles = 7.0, approaching = true, showingBack = false, approach = approach, release = release))
    assert( ! DarkTemplarStaticStandoff.shouldStep(distTiles = 7.26, approaching = false, showingBack = false, approach = approach, release = release))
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
    assert(DarkTemplarStaticStandoff.standoffLatched(1, 7.2, approaching = false, showingBack = false, approach = approach, release = release))
    assert( ! DarkTemplarStaticStandoff.standoffLatched(1, 7.26, approaching = false, showingBack = false, approach = approach, release = release))
  }

  test("the tangent point slides around the gun toward the goal") {
    // Owner order: a blade whose prey stands past a Photon
    // Cannon circles the range circle on the tangent instead
    // of walking the diameter into the standoff and stopping.
    val tangent = DarkTemplarStaticStandoff.tangentPoint(Pixel(640, 0), Pixel(0, 0), 320.0, Pixel(0, -640))
    assert(math.abs(tangent.pixelDistance(Pixel(0, 0)) - 320.0) <= 2.0)
    assert(tangent.y < 0, "the goal-side tangent wins")
    val inside = DarkTemplarStaticStandoff.tangentPoint(Pixel(100, 0), Pixel(0, 0), 320.0, Pixel(0, -640))
    assert(inside.y < 0)
    assert(math.abs(inside.pixelDistance(Pixel(0, 0)) - 320.0) <= 2.0, "inside slides the rim, never across the center")
    assert(DarkTemplarStaticStandoff.segmentBlocked(Pixel(640, 0), Pixel(0, 0), 320.0, Pixel(-640, 0)))
    assert( ! DarkTemplarStaticStandoff.segmentBlocked(Pixel(640, 0), Pixel(0, 0), 320.0, Pixel(0, -640)))
    assert( ! DarkTemplarStaticStandoff.segmentBlocked(Pixel(320, 0), Pixel(0, 0), 320.0, Pixel(640, 0)))
    assert(DarkTemplarStaticStandoff.beyondGun(goalDistTiles = 8.0, approachTiles = 7.15))
    assert( ! DarkTemplarStaticStandoff.beyondGun(goalDistTiles = 7.15, approachTiles = 7.15))
  }
}
