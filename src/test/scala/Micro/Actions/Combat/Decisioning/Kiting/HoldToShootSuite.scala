package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class HoldToShootSuite extends AnyFunSuite {

  test("a runner never holds") {
    assert( ! HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 0, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = -2, holdMarginFrames = 5))
  }

  test("an early hold fires on a head-on chase, never on a runner") {
    // Owner order (1Drag_v_1Zeal): walking out to meet a closing
    // chaser donates the duel - a committed run straight at us earns
    // the hold before it arrives. A runner that looks away never holds.
    assert(HoldToShoot.entersEarly(closing = true, facingUs = true, inRange = false))
    assert( ! HoldToShoot.entersEarly(closing = true, facingUs = false, inRange = false))
    assert( ! HoldToShoot.entersEarly(closing = false, facingUs = true, inRange = false))
    assert( ! HoldToShoot.entersEarly(closing = true, facingUs = true, inRange = true))
  }

  test("an early hold releases stopped or turned-away chasers without range") {
    // Small by design: over-waiting parks the hull forever doing
    // nothing. In range the shot still owns the frame.
    assert(HoldToShoot.releasesEarly(inRange = true, closing = false, facingUs = true) == false)
    assert(HoldToShoot.releasesEarly(inRange = true, closing = true, facingUs = true) == false)
    assert(HoldToShoot.releasesEarly(inRange = false, closing = false, facingUs = true))
    assert(HoldToShoot.releasesEarly(inRange = false, closing = true, facingUs = false))
  }

  test("a ready gun waits for a later arrival") {
    assert(HoldToShoot.shouldStand(gapPx = 300, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 4, holdMarginFrames = 5))
  }

  test("a gun ready past arrival keeps kiting") {
    assert( ! HoldToShoot.shouldStand(gapPx = 200, effectiveRangePx = 128, cooldownLeft = 30, latencyFrames = 3, closingPxPerFrame = 4, holdMarginFrames = 5))
  }

  test("inside effective range a ready gun holds, a cooling gun kites") {
    assert(HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 0, closingPxPerFrame = 4, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 8, latencyFrames = 0, closingPxPerFrame = 4, holdMarginFrames = 5))
  }

  test("inside effective range a loaded gun holds through order latency") {
    // The chaser is already here; waiting out the order delay on foot
    // is still a hold, not a kite - latency never unloads the gun.
    assert(HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 4, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 8, latencyFrames = 3, closingPxPerFrame = 4, holdMarginFrames = 5))
  }

  test("the Vulture first branch reads our reach, not the Vulture's") {
    // Own reach 128, Vulture reach 160: at 144px a ready gun cannot
    // reply, so a non-closing Vulture never pins the hold - the call
    // site passes our range, never the chaser's.
    assert( ! HoldToShoot.shouldStandVsVulture(distPx = 144, rangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 0, foeFacingUs = false))
    assert( ! HoldToShoot.shouldStandVsVulture(distPx = 144, rangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 4, foeFacingUs = false))
  }

  test("effective range grows with windup, shrinks with braking, floors at zero") {
    assert(HoldToShoot.effectiveRange(foeReachPx = 32, foeSpeedPxPerFrame = 4, windupFrames = 5, brakingPx = 10) == 42)
    assert(HoldToShoot.effectiveRange(foeReachPx = 32, foeSpeedPxPerFrame = 4, windupFrames = 0, brakingPx = 100) == 0)
  }

  test("a nearly-ready gun shoots a Vulture in range instead of kiting") {
    // Dragoon reach 128: inside it with cooldown 5 the Vulture eats steel.
    assert(HoldToShoot.shouldStandVsVulture(100, 128, 5, 3, 4, foeFacingUs = true))
    assert(HoldToShoot.shouldStandVsVulture(100, 128, 0, 3, 4, foeFacingUs = false))
  }

  test("a cooling gun keeps kiting a Vulture it cannot punish") {
    assert( ! HoldToShoot.shouldStandVsVulture(100, 128, 6, 3, 4, foeFacingUs = false))
  }

  test("a head-on Vulture meets the shot at bonus reach") {
    // 1.5x reach is 192: closing fast with a hot gun holds from 260 out,
    // and point-blank at the bonus edge with no latency holds too - but a
    // runner or a sideways Vulture never does.
    assert(HoldToShoot.shouldStandVsVulture(260, 128, 0, 3, 8, foeFacingUs = true))
    assert(HoldToShoot.shouldStandVsVulture(190, 128, 0, 0, 8, foeFacingUs = true))
    assert( ! HoldToShoot.shouldStandVsVulture(190, 128, 0, 3, 8, foeFacingUs = false))
    assert( ! HoldToShoot.shouldStandVsVulture(190, 128, 0, 3, 0, foeFacingUs = true))
  }

  test("a ready Dragoon potshots a head-on Vulture past its own reach") {
    // Own reach 128 plus 1.5 tiles (48): 176 shoots, 177 holds fire.
    assert(HoldToShoot.shouldPotshotVulture(176, 128, 5, foeFacingUs = true))
    assert(HoldToShoot.shouldPotshotVulture(0, 128, 0, foeFacingUs = true))
    assert( ! HoldToShoot.shouldPotshotVulture(177, 128, 5, foeFacingUs = true))
  }

  test("a cooling gun or a sideways Vulture holds the potshot") {
    assert( ! HoldToShoot.shouldPotshotVulture(100, 128, 6, foeFacingUs = true))
    assert( ! HoldToShoot.shouldPotshotVulture(100, 128, 0, foeFacingUs = false))
  }
}
