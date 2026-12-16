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

  test("inside the release edge the hull holds its ground, whatever its motion") {
    // Owner order (BetaStar f13749-f13848): at the cannon edge the
    // blade stops and keeps swinging - no stride out, no escape
    // flee. Velocity and facing no longer gate the hold at all.
    val release = DarkTemplarStaticStandoff.releaseTiles(range, whole)
    assert(DarkTemplarStaticStandoff.shouldHold(distTiles = 7.25, release = release))
    assert(DarkTemplarStaticStandoff.shouldHold(distTiles = 7.15, release = release))
    assert(DarkTemplarStaticStandoff.shouldHold(distTiles = 0.0, release = release))
    assert( ! DarkTemplarStaticStandoff.shouldHold(distTiles = 7.26, release = release))
  }

  test("deeper than the inside edge the hull nudges a tenth of a tile") {
    // Cannon numbers (owner order): hold out to 7.25, nudge only
    // inside 7.10; the wound band rides on both edges alike.
    assert(math.abs(DarkTemplarStaticStandoff.insideTiles(range, whole) - 7.10) < 1e-9)
    assert(math.abs(DarkTemplarStaticStandoff.insideTiles(range, bloodied) - 14.10) < 1e-9)
    assert(DarkTemplarStaticStandoff.shouldNudge(distTiles = 7.10, gunRangeTiles = range, woundBonusTiles = whole))
    assert(DarkTemplarStaticStandoff.shouldNudge(distTiles = 4.0, gunRangeTiles = range, woundBonusTiles = whole))
    assert( ! DarkTemplarStaticStandoff.shouldNudge(distTiles = 7.11, gunRangeTiles = range, woundBonusTiles = whole))
    assert( ! DarkTemplarStaticStandoff.shouldNudge(distTiles = 7.2, gunRangeTiles = range, woundBonusTiles = whole))
    val nudged = DarkTemplarStaticStandoff.nudgeAway(Pixel(0, 0), Pixel(320, 0))
    assert(nudged.y == 0)
    assert(nudged.x < 0)
    assert(math.abs(Pixel(0, 0).pixelDistance(nudged) - 0.1 * 32.0) <= 1.0)
  }

  test("the circle rim carries both boxes past the edge band") {
    // The band is edge-to-edge, the tangent slide center-to-center:
    // the bare edge tiles as a center radius circled a full tile
    // inside the gun's reach - the rim adds gun half plus own half.
    val approach = DarkTemplarStaticStandoff.approachTiles(range, whole)
    val rim = DarkTemplarStaticStandoff.circleRadiusPx(approach, gunHalfPx = 32.0, ownHalfPx = 16.0)
    assert(math.abs(rim - (7.15 * 32.0 + 48.0)) < 1e-9)
  }

  test("the latch enters sharp and releases past the edge") {
    DarkTemplarStaticStandoff.reset()
    val release = DarkTemplarStaticStandoff.releaseTiles(range, whole)
    assert(DarkTemplarStaticStandoff.standoffLatched(1, 7.05, release = release))
    assert(DarkTemplarStaticStandoff.standoffLatched(1, 7.2, release = release))
    assert( ! DarkTemplarStaticStandoff.standoffLatched(1, 7.26, release = release))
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
