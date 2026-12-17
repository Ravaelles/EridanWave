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

  test("the latch holds between the edges and releases inside one tile") {
    // One road back (owner order): entry past three, held through
    // the band, released only on arrival - both retreat writers
    // (march terminus, micro planner) tick this same memory.
    val id = 88001
    assert(FixRetreat.holdReturn(id, 4.0))
    assert(FixRetreat.holdReturn(id, 2.0))
    assert(FixRetreat.holdReturn(id, 1.5))
    assert( ! FixRetreat.holdReturn(id, 0.9))
    assert( ! FixRetreat.holdReturn(id, 2.0))
    assert(FixRetreat.holdReturn(id, 3.5))
  }
}
