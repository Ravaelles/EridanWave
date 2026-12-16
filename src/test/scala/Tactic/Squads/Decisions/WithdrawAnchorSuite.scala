package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class WithdrawAnchorSuite extends AnyFunSuite {

  test("the first reachable anchor down the chain holds the withdrawal") {
    // Fallback chain (owner order): middle choke, then natural,
    // then home - each anchor holds until the next takes over.
    assert(WithdrawAnchor.anchor((0.0, 0.0), Seq((Some((100.0, 200.0)), true), (Some((50.0, 60.0)), true))) == ((100.0, 200.0)))
    assert(WithdrawAnchor.anchor((0.0, 0.0), Seq((Some((100.0, 200.0)), false), (Some((50.0, 60.0)), true))) == ((50.0, 60.0)))
  }

  test("unknown and unreached anchors are skipped, home is last") {
    assert(WithdrawAnchor.anchor((0.0, 0.0), Seq((None, true), (Some((50.0, 60.0)), true))) == ((50.0, 60.0)))
    assert(WithdrawAnchor.anchor((0.0, 0.0), Seq((Some((100.0, 200.0)), false), (Some((50.0, 60.0)), false))) == ((0.0, 0.0)))
    assert(WithdrawAnchor.anchor((0.0, 0.0), Seq.empty) == ((0.0, 0.0)))
  }
}
