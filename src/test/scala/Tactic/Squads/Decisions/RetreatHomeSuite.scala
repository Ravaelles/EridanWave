package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class RetreatHomeSuite extends AnyFunSuite {

  test("the continuation reads the same twelve tiles as every local bar") {
    // One window for the local fight: the continuation, the wall push,
    // the skim reads and the cannon discipline never disagree about
    // whose fight a hull stands in.
    assert(RetreatHome.localTiles == MarchDress.pushLocalTiles)
    assert(RetreatHome.localTiles == 12.0)
  }
}
