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
    assert( ! HoldToShoot.shouldStandVsVulture(distPx = 144, rangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 0, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(distPx = 144, rangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 4, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
  }

  test("the approach lead follows the chaser's own speed") {
    // Owner order: approachBonus was one flat 1.5x for every chaser -
    // too high, it planted vs slow zealots from six tiles out. The lead
    // is frames of closure capped by the chaser's own top speed
    // (upgrade-aware, so a speedling earns more than a slowling): fast
    // vultures earn more reach, slow zealots less, and a stood chaser
    // earns none. Partial commitment discounts the bonus by
    // construction - a veering chaser cannot strand the plant, because
    // only its head-on component ever counted.
    assert(HoldToShoot.approachLeadFrames == 2.0)
    assert(HoldToShoot.approachBonusPx(closingPxPerFrame = 8, chaserTopSpeedPxPerFrame = 8) ==
      2 * HoldToShoot.approachBonusPx(closingPxPerFrame = 4, chaserTopSpeedPxPerFrame = 4))
    assert(HoldToShoot.approachBonusPx(closingPxPerFrame = 0, chaserTopSpeedPxPerFrame = 8) == 0)
    assert(HoldToShoot.approachBonusPx(closingPxPerFrame = 4, chaserTopSpeedPxPerFrame = 8) ==
      HoldToShoot.approachBonusPx(closingPxPerFrame = 4, chaserTopSpeedPxPerFrame = 4))
  }

  test("a slowlot-scale lead kites the cooling gun instead of standing it") {
    // Owner order (1Drag_v_1Zeal, 9-hit vintage): the 2.0 lead stood a
    // cooling dragoon while the slowlot closed from ~2 tiles to contact
    // every cycle - the race credited the chaser too little to decline
    // the stand. A/B 1v1 x4 at 3.0 read FLAT (hits 8.0 vs 8.0, kills
    // 563 vs ~540-560): the volley already fires the instant the gun is
    // ready, so a stricter race only moves feet that were already
    // kiting - the binding constraint is leg movement, not the race.
    // REVERTED to 2.0; the row pins the decided boundary.
    assert(HoldToShoot.approachBonusPx(closingPxPerFrame = 3, chaserTopSpeedPxPerFrame = 3) == 6.0)
    val effRange = 32.0 + HoldToShoot.approachBonusPx(closingPxPerFrame = 3, chaserTopSpeedPxPerFrame = 3)
    assert(HoldToShoot.shouldStand(gapPx = 87, effectiveRangePx = effRange, cooldownLeft = 8, latencyFrames = 3, closingPxPerFrame = 3, holdMarginFrames = 5))
    assert(HoldToShoot.shouldStand(gapPx = 87, effectiveRangePx = effRange, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 3, holdMarginFrames = 5))
  }

  test("a fast chaser plants from farther out than a slow one") {
    // Same gap, same hot gun: the vulture's speed already holds at
    // 140 while the zealot still kites into its smaller edge - the old
    // flat 192 planted both from six tiles.
    assert(HoldToShoot.shouldStandVsVulture(140, 128, 0, 3, 8, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(140, 128, 0, 3, 4, foeFacingUs = true, chaserTopSpeedPxPerFrame = 4))
  }

  test("effective range grows with windup, shrinks with braking, floors at zero") {
    assert(HoldToShoot.effectiveRange(foeReachPx = 32, foeSpeedPxPerFrame = 4, windupFrames = 5, brakingPx = 10) == 42)
    assert(HoldToShoot.effectiveRange(foeReachPx = 32, foeSpeedPxPerFrame = 4, windupFrames = 0, brakingPx = 100) == 0)
  }

  test("a nearly-ready gun shoots a Vulture in range instead of kiting") {
    // Dragoon reach 128: inside it with cooldown 5 the Vulture eats steel.
    assert(HoldToShoot.shouldStandVsVulture(100, 128, 5, 3, 4, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert(HoldToShoot.shouldStandVsVulture(100, 128, 0, 3, 4, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
  }

  test("a cooling gun keeps kiting a Vulture it cannot punish") {
    assert( ! HoldToShoot.shouldStandVsVulture(100, 128, 6, 3, 4, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
  }

  test("a head-on Vulture meets the shot at speed-scaled reach") {
    // Vulture top speed 8 with 2 lead frames is 144, not the old flat
    // 192: closing fast with a hot gun holds from 260 out, and at the
    // scaled edge with no latency holds too - 160 kites on into the
    // margin band and plants on arrival instead of standing through
    // it. A runner or a sideways Vulture never holds.
    assert(HoldToShoot.shouldStandVsVulture(260, 128, 0, 3, 8, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert(HoldToShoot.shouldStandVsVulture(144, 128, 0, 0, 8, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(160, 128, 0, 0, 8, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(190, 128, 0, 3, 8, foeFacingUs = false, chaserTopSpeedPxPerFrame = 8))
    assert( ! HoldToShoot.shouldStandVsVulture(190, 128, 0, 3, 0, foeFacingUs = true, chaserTopSpeedPxPerFrame = 8))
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
