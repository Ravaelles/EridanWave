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
  }
}
