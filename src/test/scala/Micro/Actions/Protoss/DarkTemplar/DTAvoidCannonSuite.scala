package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

/**
 * Pins for the cannon keep-out ring ported from EriWave2 (owner
 * order 2026-12-24): completed Photon Cannons keep a Dark
 * Templar outside 7.65 edge tiles, latched until clear past
 * eight - and a goal past the gun slides ALONG the ring instead
 * of trading Approach/Retreat frames on the edge (Stardust
 * trace f10536+: 12-frame Approach <-> Retreat metronome).
 */
class DTAvoidCannonSuite extends AnyFunSuite {

  test("the keep-out edge grows with wounds: base plus wound bonus") {
    assert(DTAvoidCannon.keepOutTiles == 7.65)
    assert(DTAvoidCannon.releaseTiles == 8.0)
    assert(DTAvoidCannon.woundBonusMaxTiles == 2.5)
    assert(DTAvoidCannon.effectiveKeepOut(woundBonusTiles = 0.0) == 7.65)
    assert(DTAvoidCannon.effectiveKeepOut(woundBonusTiles = 2.5) == 10.15)
    assert(DTAvoidCannon.effectiveRelease(woundBonusTiles = 0.0) == 8.0)
    assert(DTAvoidCannon.effectiveRelease(woundBonusTiles = 2.5) == 10.5)
    assert(DTAvoidCannon.insideKeepOut(distTiles = 7.64, woundBonusTiles = 0.0))
    assert(!DTAvoidCannon.insideKeepOut(distTiles = 7.65, woundBonusTiles = 0.0))
    assert(DTAvoidCannon.insideKeepOut(distTiles = 10.14, woundBonusTiles = 2.5))
    assert(!DTAvoidCannon.insideKeepOut(distTiles = 10.15, woundBonusTiles = 2.5))
  }

  test("rooted at the ring, the blade eases a tenth tile out") {
    assert(DTAvoidCannon.stillStepTiles == 0.1)
    assert(DTAvoidCannon.stillFrames == 2)
    assert(DTAvoidCannon.stillEnough(0.0))
    assert(!DTAvoidCannon.stillEnough(0.01))
  }

  test("the latch enters sharp at the edge and releases past eight") {
    DTAvoidCannon.reset()
    assert(DTAvoidCannon.avoidLatched(1, 7.29, woundBonusTiles = 0.0))
    assert(DTAvoidCannon.avoidLatched(1, 7.8, woundBonusTiles = 0.0))
    assert(!DTAvoidCannon.avoidLatched(1, 8.01, woundBonusTiles = 0.0))
    assert(!DTAvoidCannon.avoidLatched(2, 7.8, woundBonusTiles = 0.0))
    assert(DTAvoidCannon.avoidLatched(2, 5.0, woundBonusTiles = 0.0))
    assert(DTAvoidCannon.avoidLatched(3, 9.0, woundBonusTiles = 2.5))
    assert(DTAvoidCannon.avoidLatched(3, 10.4, woundBonusTiles = 2.5))
    assert(!DTAvoidCannon.avoidLatched(3, 10.51, woundBonusTiles = 2.5))
  }

  test("a goal past the cannon blocks the segment, a clear one does not") {
    val own = Pixel(0, 0)
    val center = Pixel(300, 0)
    val goalPast = Pixel(600, 0)
    val goalClear = Pixel(0, 600)
    assert(DTAvoidCannon.segmentBlocked(own, center, 250.0, goalPast))
    assert(!DTAvoidCannon.segmentBlocked(own, center, 250.0, goalClear))
  }

  test("the tangent point stays on the ring, advancing toward the goal side") {
    val center = Pixel(300, 0)
    val own = Pixel(300, -250)
    val goal = Pixel(600, 0)
    val slide = DTAvoidCannon.tangentPoint(own, center, 250.0, goal)
    val radius = slide.pixelDistance(center)
    assert(math.abs(radius - 250.0) < 2.0, s"tangent point left the ring (radius ${radius}px)")
    // one bounded slide step: never chords across the diameter
    assert(slide.x > own.x, "slide did not advance toward the goal side")
    assert(slide.pixelDistance(own) < 250.0, "slide stepped arbitrarily far in one frame")
  }

  test("a building inside a completed cannon's reach is protected, one outside is fair prey") {
    // DarkTemplarEvade.isProtected: hull within 15 tiles of the
    // target and the target inside the gun's own reach.
    assert(DarkTemplarEvade.isProtected(distToTargetTiles = 5.0, targetToGunTiles = 2.0, gunRangeTiles = 7.0))
    assert(!DarkTemplarEvade.isProtected(distToTargetTiles = 5.0, targetToGunTiles = 9.0, gunRangeTiles = 7.0))
    assert(!DarkTemplarEvade.isProtected(distToTargetTiles = 20.0, targetToGunTiles = 2.0, gunRangeTiles = 7.0))
  }
}
