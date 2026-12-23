package Macro.Facts

import org.scalatest.funsuite.AnyFunSuite

class MacroCountingSuite extends AnyFunSuite {

  test("dark templar likelihood fires on rush shape, zealot speed, or any shown indicator") {
    assert(MacroFacts.darkTemplarLikely(dtRush = true, zealotSpeedShown = false, shownIndicators = 0))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = true, shownIndicators = 0))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 1))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 7))
    // the blind read behind the BetaStar Robo delay: nothing shown yet
    assert( ! MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 0))
  }

  test("zealot production stops on mutalisk transition only with gas banked past 150") {
    assert(MacroFacts.mutaliskZealotStopGas == 150)
    // mutalisks likely + gas banked: zealot pumps stop (dragoons take the gates)
    assert(MacroFacts.stopsZealotProduction(isZealot = true, mutalisksLikely = true, gas = 151))
    assert(MacroFacts.stopsZealotProduction(isZealot = true, mutalisksLikely = true, gas = 600))
    // at or below the gas line zealots keep coming (opening shape)
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, mutalisksLikely = true, gas = 150))
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, mutalisksLikely = true, gas = 100))
    // no mutalisk transition: production untouched, whatever the bank
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, mutalisksLikely = false, gas = 600))
    // other units are never gated by this rule
    assert( ! MacroFacts.stopsZealotProduction(isZealot = false, mutalisksLikely = true, gas = 600))
  }

  test("base cannon minimums step up at two and five mutalisks (owner order 2026-12-23)") {
    assert(MacroFacts.mutaliskTierOneCount == 2)
    assert(MacroFacts.mutaliskTierTwoCount == 5)
    // below the transition: no minimum - an uncovered base is fine
    assert(MacroFacts.minimumCannonsPerBase(enemyMutalisks = 0) == 0)
    assert(MacroFacts.minimumCannonsPerBase(enemyMutalisks = 1) == 0)
    // first tier: every base holds at least one cannon
    assert(MacroFacts.minimumCannonsPerBase(enemyMutalisks = 2) == 1)
    assert(MacroFacts.minimumCannonsPerBase(enemyMutalisks = 4) == 1)
    // second tier: at least two per base
    assert(MacroFacts.minimumCannonsPerBase(enemyMutalisks = 5) == 2)
    assert(MacroFacts.minimumCannonsPerBase(enemyMutalisks = 12) == 2)
  }
}
