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
    assert( ! HoldToShoot.shouldPotshotVulture(150, 128, 0, foeFacingUs = false))
  }

  test("a Vulture already inside our reach gets shot regardless of facing (owner order 2026-12-29)") {
    // Iron Bot trace GAME_04FD82B1 f11435-11635: vultures orbited
    // dragoons at <1 tile - approach speed ~0 sideways, so the
    // facing term never passed and the potshot never fired while
    // the hull circled. Inside own reach the shot is already
    // lethal-range: facing only gates the closing-from-outside
    // bonus-reach shot.
    assert(HoldToShoot.shouldPotshotVulture(32, 128, 0, foeFacingUs = false))
    assert(HoldToShoot.shouldPotshotVulture(128, 128, 4, foeFacingUs = false))
    assert( ! HoldToShoot.shouldPotshotVulture(129, 128, 4, foeFacingUs = false))
  }

  test("knobs are the owner-order values") {
    assert(HoldToShoot.attackCooldownFrames == 4)
    assert(HoldToShoot.potshotBonusTiles == 1.5)
    assert(HoldToShoot.holdMarginFrames == 5)
    assert(HoldToShoot.approachLeadFrames == 2.0)
  }

  // ---- the hold race (adapted rows from the old tree's suite) ----

  test("a runner never holds; a stationary target already in range plants (owner order 2026-12-28)") {
    // 1Drag_v_1Drag reproduction: vs a planted equal dragoon
    // (closing 0) the old veto forced Approach/Reposition churn
    // and donated volleys - a stationary in-range target plants
    // and trades, at any cooldown.
    assert(HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 0, holdMarginFrames = 5))
    assert(HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 40, latencyFrames = 3, closingPxPerFrame = 0, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStand(gapPx = 200, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = 0, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStand(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, closingPxPerFrame = -2, holdMarginFrames = 5))
    // race variant mirrors it
    assert(HoldToShoot.shouldStandRace(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 40, latencyFrames = 3, enemyApproachPxPerFrame = 0, ourTowardEnemyPxPerFrame = 0, brakingFrames = 4, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStandRace(gapPx = 100, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3, enemyApproachPxPerFrame = -2, ourTowardEnemyPxPerFrame = 0, brakingFrames = 4, holdMarginFrames = 5))
    // stationary enemy counts as aligned (speed zero is not sideways)
    assert(HoldToShoot.alignedApproach(enemyApproachPxPerFrame = 0, enemySpeedPxPerFrame = 0))
    assert( ! HoldToShoot.alignedApproach(enemyApproachPxPerFrame = 0, enemySpeedPxPerFrame = 3.9))
  }

  test("closing deadband: stationary band reads zero, fleeing stays negative (branch review 2026-12-28)") {
    // The old seam clamp max(0, raw - 0.25) mapped a fleeing
    // approach to 0, defeating the kernels' runner veto in the
    // v1 path. Signed band: inside +-0.25 stationary, fleeing
    // passes through negative, closing subtracts the band.
    assert(HoldToShoot.closingDeadbandPxPerFrame == 0.25)
    assert(HoldToShoot.closingAfterDeadband(0.0) == 0.0)
    assert(HoldToShoot.closingAfterDeadband(-0.25) == 0.0)
    assert(HoldToShoot.closingAfterDeadband(0.25) == 0.0)
    assert(HoldToShoot.closingAfterDeadband(-0.26) == -0.26)
    assert(HoldToShoot.closingAfterDeadband(-3.9) == -3.9)
    assert(Math.abs(HoldToShoot.closingAfterDeadband(4.0) - 3.75) < 1e-9)
    assert(Math.abs(HoldToShoot.closingAfterDeadband(0.3) - 0.05) < 1e-9)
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

  // effectiveRange/entersEarly/releasesEarly stayed behind in the
  // old tree: no production consumer here (review fix - dead
  // kernels deleted with their rows).

  // ---- vector race v2 (owner order 2026-12-27): both velocity
  // components along the gap axis, braking allowance, alignment ----

  test("v2 knobs are the owner-order values") {
    assert(HoldToShoot.brakingFrames == 4)
    assert(HoldToShoot.alignmentCosMin == 0.5)
  }

  test("the race accounts for our own motion during braking") {
    // Stopped us, head-on zealot: arrival after the braking allowance.
    assert(HoldToShoot.shouldStandRace(
      gapPx = 300, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3,
      enemyApproachPxPerFrame = 4, ourTowardEnemyPxPerFrame = 0,
      brakingFrames = 4, holdMarginFrames = 5))
    // Fleeing at the chaser's exact speed: relative closing is zero
    // NOW, but post-stop arrival is finite and the gun beats it.
    assert(HoldToShoot.shouldStandRace(
      gapPx = 300, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3,
      enemyApproachPxPerFrame = 4, ourTowardEnemyPxPerFrame = -4,
      brakingFrames = 4, holdMarginFrames = 5))
    // Charging in on a long cooldown: braking eats the gap and the
    // gun cannot be ready - never plant.
    assert( ! HoldToShoot.shouldStandRace(
      gapPx = 200, effectiveRangePx = 128, cooldownLeft = 30, latencyFrames = 3,
      enemyApproachPxPerFrame = 4, ourTowardEnemyPxPerFrame = 4,
      brakingFrames = 4, holdMarginFrames = 5))
  }

  test("arrival during braking needs a loaded gun") {
    assert(HoldToShoot.shouldStandRace(
      gapPx = 120, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3,
      enemyApproachPxPerFrame = 4, ourTowardEnemyPxPerFrame = 0,
      brakingFrames = 4, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStandRace(
      gapPx = 120, effectiveRangePx = 128, cooldownLeft = 4, latencyFrames = 3,
      enemyApproachPxPerFrame = 4, ourTowardEnemyPxPerFrame = 0,
      brakingFrames = 4, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStandRace(
      gapPx = 120, effectiveRangePx = 128, cooldownLeft = 8, latencyFrames = 3,
      enemyApproachPxPerFrame = 4, ourTowardEnemyPxPerFrame = 0,
      brakingFrames = 4, holdMarginFrames = 5))
  }

  test("a runner or a receding chaser never plants the race") {
    assert( ! HoldToShoot.shouldStandRace(
      gapPx = 300, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3,
      enemyApproachPxPerFrame = 0, ourTowardEnemyPxPerFrame = 0,
      brakingFrames = 4, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStandRace(
      gapPx = 300, effectiveRangePx = 128, cooldownLeft = 0, latencyFrames = 3,
      enemyApproachPxPerFrame = -2, ourTowardEnemyPxPerFrame = 0,
      brakingFrames = 4, holdMarginFrames = 5))
  }

  test("readiness boundary: ready in time plants, one frame late kites") {
    // gap 200, eff 128, braking 0: reachIn = 72/4 = 18 frames.
    assert(HoldToShoot.shouldStandRace(
      gapPx = 200, effectiveRangePx = 128, cooldownLeft = 10, latencyFrames = 0,
      enemyApproachPxPerFrame = 4, ourTowardEnemyPxPerFrame = 0,
      brakingFrames = 0, holdMarginFrames = 5))
    assert( ! HoldToShoot.shouldStandRace(
      gapPx = 200, effectiveRangePx = 128, cooldownLeft = 20, latencyFrames = 0,
      enemyApproachPxPerFrame = 4, ourTowardEnemyPxPerFrame = 0,
      brakingFrames = 0, holdMarginFrames = 5))
  }

  test("the rendezvous aim range offsets weapon range by closure frames") {
    // Calibrated default -1 frame (1Zeal sweep): aim point one
    // closure-frame inside weapon range.
    assert(HoldToShoot.aimRangePx(128, closingPxPerFrame = 4, aimFrames = -1) == 124.0)
    assert(HoldToShoot.aimRangePx(128, closingPxPerFrame = 4, aimFrames = 0) == 128.0)
    assert(HoldToShoot.aimRangePx(128, closingPxPerFrame = 4, aimFrames = 2) == 136.0)
    // A receding or still enemy earns no offset either way.
    assert(HoldToShoot.aimRangePx(128, closingPxPerFrame = -3, aimFrames = 2) == 128.0)
    assert(HoldToShoot.aimRangePx(128, closingPxPerFrame = 0, aimFrames = -1) == 128.0)
    // Wild env aims clamp at zero instead of a negative range.
    assert(HoldToShoot.aimRangePx(128, closingPxPerFrame = 4, aimFrames = -40) == 0.0)
  }

  test("rendezvous center distance bridges the edge allowance by half-dims (review fix Major 2)") {
    // Dragoon (26) vs zealot (20): edge 128 -> center 151.
    assert(HoldToShoot.rendezvousCenterPx(128.0, ownDimMax = 26, foeDimMax = 20) == 151.0)
    assert(HoldToShoot.rendezvousCenterPx(100.0, ownDimMax = 32, foeDimMax = 32) == 132.0)
    assert(HoldToShoot.rendezvousCenterPx(0.0, ownDimMax = 26, foeDimMax = 20) == 23.0)
  }

  test("rendezvous reachability counts movement frames, not latency dead time") {
    // Ready gun (cd 0): only the latency horizon counts, not readyIn.
    assert(HoldToShoot.rendezvousReachable(distPx = 12.0, topSpeedPxPerFrame = 4.25, cooldownLeft = 0, latencyFrames = 3))
    assert( ! HoldToShoot.rendezvousReachable(distPx = 13.0, topSpeedPxPerFrame = 4.25, cooldownLeft = 0, latencyFrames = 3))
    // Cooling gun: the cooldown itself is the movement window.
    assert(HoldToShoot.rendezvousReachable(distPx = 170.0, topSpeedPxPerFrame = 4.25, cooldownLeft = 40, latencyFrames = 3))
    assert( ! HoldToShoot.rendezvousReachable(distPx = 171.0, topSpeedPxPerFrame = 4.25, cooldownLeft = 40, latencyFrames = 3))
  }

  test("a plant clears only when every approaching threat's race passes (review fix Major 4)") {
    assert(HoldToShoot.plantClears(Seq(true)))
    assert(HoldToShoot.plantClears(Seq(true, true)))
    assert( ! HoldToShoot.plantClears(Seq(true, false)))
    assert( ! HoldToShoot.plantClears(Seq(false)))
    assert( ! HoldToShoot.plantClears(Seq.empty))
  }

  // shouldPotshotCloser (kind-blind closer potshot) deleted with
  // its seam widening (owner order 2026-12-27, BetaStar trace:
  // AlwaysAttack at ordinary units is fatal - special victims
  // only). alignedApproach stays for the race gates.
}
