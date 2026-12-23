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

  test("choke penalty: base quarter plus narrowness-scaled extra, clamped at five tiles") {
    // owner formula direction: narrower passage, bigger penalty
    assert(JudgmentModifiers.chokePenalty(widthTiles = 3.0) == 0.5)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 2.0) == 0.5)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 4.0) == 0.375)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 5.0) == 0.25)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 9.0) == 0.25)
  }
}
