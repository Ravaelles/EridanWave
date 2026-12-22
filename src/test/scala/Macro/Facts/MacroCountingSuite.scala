package Macro.Facts

import org.scalatest.funsuite.AnyFunSuite

class MacroCountingSuite extends AnyFunSuite {

  // The kernel lives on the trait for MacroFacts; exercise it via a
  // minimal concrete subclass is unnecessary - the predicate is
  // pure, so call it through MacroFacts itself (object extends the
  // trait's counting surface used by production reads).
  test("dark templar likelihood fires on rush shape, zealot speed, or any shown indicator") {
    assert(MacroFacts.darkTemplarLikely(dtRush = true, zealotSpeedShown = false, shownIndicators = 0))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = true, shownIndicators = 0))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 1))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 7))
    // blind read: no indicator at all - the BetaStar opening shape
    assert( ! MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 0))
  }
}
