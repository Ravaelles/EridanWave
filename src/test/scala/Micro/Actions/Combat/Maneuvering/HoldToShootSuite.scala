package Micro.Actions.Combat.Maneuvering

import org.scalatest.funsuite.AnyFunSuite

// Adapted port from f/dropped-messy-2026 HoldToShootSuite (vulture
// rows): same kernel shape; the cooldown threshold is this tree's
// owner-order value 4 (the old tree shipped 5).
class HoldToShootSuite extends AnyFunSuite {

  test("a nearly-ready Dragoon potshots a head-on Vulture past its own reach") {
    // Own reach 128 (class-raw dragoon gun, matches the old suite's
    // fixture) plus 1.5 tiles (48): 176 shoots, 177 holds fire.
    assert(HoldToShoot.shouldPotshotVulture(176, 128, 4, foeFacingUs = true))
    assert(HoldToShoot.shouldPotshotVulture(0, 128, 0, foeFacingUs = true))
    assert( ! HoldToShoot.shouldPotshotVulture(177, 128, 4, foeFacingUs = true))
  }

  test("a cooling gun or a sideways Vulture holds the potshot") {
    assert( ! HoldToShoot.shouldPotshotVulture(100, 128, 5, foeFacingUs = true))
    assert( ! HoldToShoot.shouldPotshotVulture(100, 128, 0, foeFacingUs = false))
  }

  test("knobs are the owner-order values") {
    assert(HoldToShoot.attackCooldownFrames == 4)
    assert(HoldToShoot.potshotBonusTiles == 1.5)
    assert(HoldToShoot.holdMarginFrames == 5)
    assert(HoldToShoot.approachLeadFrames == 2.0)
  }

  // ---- the hold race (adapted rows from the old tree's suite) ----

  test("a runner never holds") {
    assert( ! HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 0, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = -2, holdMarginFrames = 5))
  }

  test("a ready gun waits for a later arrival; a gun ready past arrival keeps kiting") {
    assert(HoldToShoot.shouldStand(gapPx = 300, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 4, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStand(gapPx = 200, effectiveRangePx = 128, cooldownLeft = 30, latencyFrames = 3, closingPxPerFrame = 4, holdMarginFrames = 5))
  }

  test("inside effective range a ready gun holds, a cooling gun kites") {
    assert(HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 0, closingPxPerFrame = 4, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 8, latencyFrames = 0, closingPxPerFrame = 4, holdMarginFrames = 5))
    // latency never unloads the gun: a loaded gun holds through it
    assert(HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 4, holdMarginFrames = 5))
  }

  test("the approach lead follows the chaser's own speed, capped by it") {
    assert(HoldToShoot.approachBonusPx(closingPxPerFrame = 8, chaserTopSpeedPxPerFrame = 8) ==
      2 * HoldToShoot.approachBonusPx(closingPxPerFrame = 4, chaserTopSpeedPxPerFrame = 4))
    assert(HoldToShoot.approachBonusPx(closingPxPerFrame = 0, chaserTopSpeedPxPerFrame = 8) == 0)
    assert(HoldToShoot.approachBonusPx(closingPxPerFrame = 4, chaserTopSpeedPxPerFrame = 8) ==
      HoldToShoot.approachBonusPx(closingPxPerFrame = 4, chaserTopSpeedPxPerFrame = 4))
    // slowlot-scale lead: partial commitment discounts by construction
    assert(HoldToShoot.approachBonusPx(closingPxPerFrame = 3, chaserTopSpeedPxPerFrame = 3) == 6.0)
  }

  test("effective range grows with windup, shrinks with braking, floors at zero") {
    assert(HoldToShoot.effectiveRange(foeReachPx = 32, foeSpeedPxPerFrame = 4, windupFrames = 5, brakingPx = 10) == 42)
    assert(HoldToShoot.effectiveRange(foeReachPx = 32, foeSpeedPxPerFrame = 4, windupFrames = 0, brakingPx = 100) == 0)
  }

  test("the Vulture first branch reads our reach, not the Vulture's") {
    assert( ! HoldToShoot.shouldStandVsVulture(distPx = 144, rangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 0, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(distPx = 144, rangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 4, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
  }

  test("a nearly-ready gun shoots a Vulture in range instead of kiting") {
    // threshold 4 here (old tree shipped 5): cd 4 inside reach holds,
    // cd 5 falls to the race and declines at this geometry.
    assert(HoldToShoot.shouldStandVsVulture(100, 128, 4, 3, 4, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(100, 128, 5, 3, 4, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert(HoldToShoot.shouldStandVsVulture(100, 128, 0, 3, 4, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
  }

  test("a head-on Vulture meets the shot at speed-scaled reach") {
    assert(HoldToShoot.shouldStandVsVulture(260, 128, 0, 3, 8, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert(HoldToShoot.shouldStandVsVulture(144, 128, 0, 0, 8, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(160, 128, 0, 0, 8, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(190, 128, 0, 3, 8, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(190, 128, 0, 3, 0, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
  }

  test("an early hold fires on a head-on chase, never on a runner") {
    assert(HoldToShoot.entersEarly(closing = true, facingUs = true, inRange = false))
    assert( ! HoldToShoot.entersEarly(closing = true, facingUs = false, inRange = false))
    assert( ! HoldToShoot.entersEarly(closing = false, facingUs = true, inRange = false))
    assert( ! HoldToShoot.entersEarly(closing = true, facingUs = true, inRange = true))
  }

  test("an early hold releases stopped or turned-away chasers without range") {
    assert( ! HoldToShoot.releasesEarly(inRange = true, closing = false, facingUs = true))
    assert( ! HoldToShoot.releasesEarly(inRange = true, closing = true, facingUs = true))
    assert(HoldToShoot.releasesEarly(inRange = false, closing = false, facingUs = true))
    assert(HoldToShoot.releasesEarly(inRange = false, closing = true, facingUs = false))
  }
}
