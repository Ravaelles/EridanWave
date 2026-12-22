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
}
