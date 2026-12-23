package Information.Battles.Types

import org.scalatest.funsuite.AnyFunSuite

class JudgmentModifiersSuite extends AnyFunSuite {

  test("linearBonus interpolates between the ends and clamps outside") {
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 3.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.25)
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 5.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.0)
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 4.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.125)
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 1.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.25)
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 9.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.0)
    assert(JudgmentModifiers.linearBonus(min = 0.0, value = 0.5, max = 1.0, returnWhenMin = 0.0, returnWhenMax = 0.25) == 0.125)
  }

  test("rich army retreat scale: half at 195 supply and 400 minerals, zero at the no-retreat lines") {
    // owner order 2026-12-23: 195+ supply and 400+ minerals -> retreat half as often
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 195, minerals = 400) == 0.5)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 195, minerals = 999) == 0.5)
    // just under either line: no bonus (194 supply is still over the
    // 150 no-retreat line at 1000 minerals, so that pair is 0.0 below)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 194, minerals = 999) == 1.0)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 200, minerals = 399) == 1.0)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 194, minerals = 1000) == 0.0)
    // no-retreat lines: 1500+ minerals alone, or 1000+ with 150+ supply
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 0, minerals = 1500) == 0.0)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 150, minerals = 1000) == 0.0)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 200, minerals = 1500) == 0.0)
    // 1000 minerals but supply under the no-retreat line: no bonus at all
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 149, minerals = 1499) == 1.0)
    // 195 supply + 1000 minerals hits the no-retreat line first (1000+ & 150+)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 195, minerals = 1000) == 0.0)
  }

  test("choke penalty: base quarter plus narrowness-scaled extra, clamped at five tiles") {
    // owner formula direction: narrower passage, bigger penalty
    assert(JudgmentModifiers.chokePenalty(widthTiles = 3.0) == 0.5)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 2.0) == 0.5)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 4.0) == 0.375)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 5.0) == 0.25)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 9.0) == 0.25)
  }
}
