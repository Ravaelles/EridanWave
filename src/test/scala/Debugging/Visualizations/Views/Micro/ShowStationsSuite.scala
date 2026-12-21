package Debugging.Visualizations.Views.Micro

import org.scalatest.funsuite.AnyFunSuite

class ShowStationsSuite extends AnyFunSuite {

  test("stations draw only for ground warriors with a slot in a visible local run") {
    def draw(isWarrior: Boolean = true, flying: Boolean = false, hasStation: Boolean = true, visibleLocal: Boolean = true) =
      ShowStations.shouldDrawStation(isWarrior, flying, hasStation, visibleLocal)
    assert(draw())
    assert( ! draw(isWarrior = false))
    assert( ! draw(flying = true))
    assert( ! draw(hasStation = false))
    assert( ! draw(visibleLocal = false))
  }

  test("the slot ring is a small spot, not a range circle") {
    assert(ShowStations.slotRingPixels == 10)
  }
}
