package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class RetreatEligibilitySuite extends AnyFunSuite {

  test("only the front forty percent nearest the enemy may retreat") {
    // Owner order: initiation rights live at the front - a hull
    // mobbed at the spearhead may fall back (and escalates the
    // whole squad with it); the rear sixty percent never starts
    // a retreat the front cannot see coming.
    assert(RetreatEligibility.frontShare == 0.4)
    assert(RetreatEligibility.isFront(rankIndex = 0, squadSize = 1))
    assert(RetreatEligibility.isFront(rankIndex = 0, squadSize = 2))
    assert( ! RetreatEligibility.isFront(rankIndex = 1, squadSize = 2))
    assert(RetreatEligibility.isFront(rankIndex = 1, squadSize = 4))
    assert( ! RetreatEligibility.isFront(rankIndex = 2, squadSize = 4))
    assert(RetreatEligibility.isFront(rankIndex = 1, squadSize = 5))
    assert( ! RetreatEligibility.isFront(rankIndex = 2, squadSize = 5))
    assert(RetreatEligibility.isFront(rankIndex = 3, squadSize = 10))
    assert( ! RetreatEligibility.isFront(rankIndex = 4, squadSize = 10))
    assert(RetreatEligibility.mayRetreat(rankIndex = 0, squadSize = 4))
    assert( ! RetreatEligibility.mayRetreat(rankIndex = 3, squadSize = 4))
  }

  test("rear hulls past formation range dress instead of walking home") {
    // Owner order: outside the front band and far from the foe,
    // the hull dresses with the line - walking home past the
    // army it guards is the detachment this rule exists to end.
    assert(RetreatEligibility.shouldDress(eligible = false, distToEnemyTiles = 15.0, dressRangeTiles = 12.0))
    assert( ! RetreatEligibility.shouldDress(eligible = false, distToEnemyTiles = 12.0, dressRangeTiles = 12.0))
    assert( ! RetreatEligibility.shouldDress(eligible = true, distToEnemyTiles = 15.0, dressRangeTiles = 12.0))
  }
}
