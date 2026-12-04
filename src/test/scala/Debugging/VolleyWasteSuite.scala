package Debugging

import ProxyBwapi.Orders
import org.scalatest.funsuite.AnyFunSuite

/**
 * Wasted-volley ledger: frames where a warrior's gun is loaded and an
 * enemy stands inside gun range plus the four-tile band, yet the frame
 * ends moving. Ported from EridanWave for cross-bot A/B comparisons
 * (identical math and format).
 */
class VolleyWasteSuite extends AnyFunSuite {

  test("bonus reach spans exactly four tiles past the gun") {
    assert(VolleyWaste.bonusReachTiles == 4.0)
    assert(VolleyWaste.inBonusReach(-10.0))
    assert(VolleyWaste.inBonusReach(0.0))
    assert(VolleyWaste.inBonusReach(4.0 * 32.0))
    assert( ! VolleyWaste.inBonusReach(4.0 * 32.0 + 1.0))
  }

  test("clean ledger reports the all-clear") {
    VolleyWaste.reset()
    assert(VolleyWaste.summary().contains("none"))
    assert(VolleyWaste.worstTotal == 0)
  }

  test("a loaded gun walking past a hittable enemy is a forgone volley") {
    assert(VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, retreating = false))
    assert(VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.MoveToGas, isWarrior = true, retreating = false))
  }

  test("a leaving hull never wastes the volley it walks past") {
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, retreating = true))
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 100, retreating = true)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 104, retreating = true)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 105, retreating = true)
    assert(VolleyWaste.worstTotal == 0)
    assert(VolleyWaste.summary().contains("none"))
  }

  test("the summary splits move-past from stuck-hold frames") {
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 100)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 103)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 104)
    val report = VolleyWaste.summary()
    assert(report.contains("move 1f") && report.contains("stuck 0f"), report)
  }
}
