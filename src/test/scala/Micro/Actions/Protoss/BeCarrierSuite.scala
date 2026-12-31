package Micro.Actions.Protoss

import org.scalatest.funsuite.AnyFunSuite

class BeCarrierSuite extends AnyFunSuite {

  test("carriers start fleeing ranged units wound-percent early (owner order 2026-12-31)") {
    // Iron trace: Goliaths were already hitting carriers
    // before the one-tile vuln trigger fired. The trigger now
    // widens by woundPercentBonus(0, 11) tiles of margin: a
    // whole carrier keeps the old 32px line, a battered one
    // starts moving when the gun is still that far from range.
    def vuln(isCarrier: Boolean = true, pixels: Double = 31.0, bonusTiles: Double = 0.0): Boolean =
      BeCarrier.carrierVulnApplies(isCarrier, pixels, bonusTiles)
    assert(vuln())
    assert( ! vuln(pixels = 32.0))
    assert(vuln(pixels = 207.0, bonusTiles = 5.5))
    assert( ! vuln(pixels = 208.0, bonusTiles = 5.5))
    assert(vuln(pixels = 32.0 + 11.0 * 32.0 - 1.0, bonusTiles = 11.0))
    assert( ! vuln(isCarrier = false))
  }
}
