package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class SunkenDisciplineSuite extends AnyFunSuite {

  test("a weak line keeps twelve tiles off live Sunkens") {
    // Owner order, PvZ grind: walking onto an outranging gun at most
    // +50% globally without a +100% local edge donates the push.
    assert(SunkenDiscipline.keepOffTiles == 12.0)
    assert(SunkenDiscipline.weakArmyScore == 150.0)
    assert(SunkenDiscipline.attackAdvantageScore == 200.0)
    assert(SunkenDiscipline.shouldKeepOff(cloaked = false, sunkenTiles = 11.9, globalScore = 150.0, localScore = 199.9))
    assert(SunkenDiscipline.shouldKeepOff(cloaked = false, sunkenTiles = 0.0, globalScore = 100.0, localScore = 100.0))
    assert( ! SunkenDiscipline.shouldKeepOff(cloaked = false, sunkenTiles = 12.0, globalScore = 150.0, localScore = 100.0))
    assert( ! SunkenDiscipline.shouldKeepOff(cloaked = false, sunkenTiles = 11.9, globalScore = 150.1, localScore = 100.0))
    // Near a Sunken the fight bar rises fifty points (owner
    // order): inside the band the lift needs +150% local - the
    // same number the static latch reads, one home for both.
    assert(SunkenDiscipline.nearBonusScore == 50.0)
    assert(SunkenDiscipline.shouldKeepOff(cloaked = false, sunkenTiles = 11.9, globalScore = 150.0, localScore = 200.0))
    assert(SunkenDiscipline.shouldKeepOff(cloaked = false, sunkenTiles = 11.9, globalScore = 150.0, localScore = 249.9))
    assert( ! SunkenDiscipline.shouldKeepOff(cloaked = false, sunkenTiles = 11.9, globalScore = 150.0, localScore = 250.0))
    assert( ! SunkenDiscipline.shouldKeepOff(cloaked = true, sunkenTiles = 0.0, globalScore = 100.0, localScore = 100.0))
  }
}
