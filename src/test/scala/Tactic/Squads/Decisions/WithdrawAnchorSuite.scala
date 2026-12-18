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

  test("hold deploy stands eight tiles off the choke center, toward home") {
    // Owner order (hold-at-anchor, 2026-12-18): the line deploys
    // in formation eight tiles off the choke center, never on
    // it - standing on the choke mouth donates the narrow
    // ground to the first attacker through.
    assert(WithdrawAnchor.deployTiles == 8.0)
    assert(WithdrawAnchor.deployPoint((0.0, 0.0), (700.0, 0.0)) == ((256.0, 0.0)))
    val (dx, dy) = WithdrawAnchor.deployPoint((0.0, 0.0), (300.0, 400.0))
    assert(Math.abs(dx - 153.6) < 0.001 && Math.abs(dy - 204.8) < 0.001)
    assert(WithdrawAnchor.deployPoint((50.0, 50.0), (50.0, 50.0)) == ((50.0, 50.0)))
  }

  test("a drastically weaker line holds its natural choke, never the middle") {
    // Owner order (BetaStar): both scores at or below 110 the
    // army defends the natural choke mouth only - walking the
    // middle while outmatched donates the game for nothing.
    assert(WithdrawAnchor.weakHoldScore == 110.0)
    assert(WithdrawAnchor.holdChokeIsNatural(unitsScore = 50.0, totalScore = 47.0))
    assert(WithdrawAnchor.holdChokeIsNatural(unitsScore = 110.0, totalScore = 110.0))
    assert( ! WithdrawAnchor.holdChokeIsNatural(unitsScore = 110.1, totalScore = 100.0))
    assert( ! WithdrawAnchor.holdChokeIsNatural(unitsScore = 100.0, totalScore = 110.1))
  }

  test("the tripwire band sits inside the deploy line") {
    // Paired band (7.5 tripwire / 8 deploy): a hull inside the
    // tripwire is a detected fault ordered back to the deploy
    // ground; the half-tile gap keeps the boundary flicker-free.
    assert(WithdrawAnchor.tripwireTiles == 7.5)
    assert(WithdrawAnchor.insideTripwire(7.49))
    assert( ! WithdrawAnchor.insideTripwire(7.5))
    assert( ! WithdrawAnchor.insideTripwire(8.0))
  }
}
