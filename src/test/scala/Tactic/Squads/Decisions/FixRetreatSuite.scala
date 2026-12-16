package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class FixRetreatSuite extends AnyFunSuite {

  test("isolation past three tiles arms the fix, arrival releases inside one") {
    // Owner order: a hull walking a retreat farther than three
    // tiles from its nearest land friend is misrouted - it walks
    // back before any homeward answer. The latch releases only
    // inside one tile, never on the entry edge.
    assert(FixRetreat.isolateTiles == 3.0)
    assert(FixRetreat.arriveTiles == 1.0)
    assert( ! FixRetreat.needsReturn(3.0))
    assert(FixRetreat.needsReturn(3.01))
    assert(FixRetreat.arrived(0.99))
    assert( ! FixRetreat.arrived(1.0))
  }
}
