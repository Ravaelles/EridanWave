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

  test("zealot production stops on live mutalisks only with gas banked past 150") {
    assert(MacroFacts.mutaliskZealotStopGas == 150)
    // live muta count at/above tier one + gas banked: zealot pumps stop
    assert(MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 2, gas = 151))
    assert(MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 9, gas = 600))
    // a lone scouted mutalisk does not stop zealots (tier-one threshold)
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 1, gas = 600))
    // at or below the gas line zealots keep coming (opening shape)
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 5, gas = 150))
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 5, gas = 100))
    // no live mutalisks (e.g. transitioned away): production untouched
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 0, gas = 600))
    // other units are never gated by this rule
    assert( ! MacroFacts.stopsZealotProduction(isZealot = false, enemyMutaliskCount = 9, gas = 600))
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

  test("banked minerals force expansion below five bases (owner order 2026-12-23)") {
    assert(MacroFacts.expansionMineralBank == 650)
    assert(MacroFacts.expansionBaseCap == 5)
    // over the bank line with fewer than five bases: expand
    assert(MacroFacts.expansionFallbackApplies(minerals = 651, bases = 3))
    assert(MacroFacts.expansionFallbackApplies(minerals = 2000, bases = 4))
    assert(MacroFacts.expansionFallbackApplies(minerals = 900, bases = 1))
    // at/under the bank line: spending stays the plans' business
    assert( ! MacroFacts.expansionFallbackApplies(minerals = 650, bases = 3))
    assert( ! MacroFacts.expansionFallbackApplies(minerals = 400, bases = 2))
    // already at the base cap: no forced expansion
    assert( ! MacroFacts.expansionFallbackApplies(minerals = 2000, bases = 5))
    assert( ! MacroFacts.expansionFallbackApplies(minerals = 2000, bases = 8))
  }
}
