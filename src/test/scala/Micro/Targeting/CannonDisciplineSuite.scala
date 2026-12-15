package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class CannonDisciplineSuite extends AnyFunSuite {

  test("a dragoon leaves cannon reach, wounded hulls earlier") {
    assert(CannonDiscipline.keepOffTiles(0.0) == 7.2)
    assert(CannonDiscipline.keepOffTiles(1.0) == 8.2)
    assert(CannonDiscipline.shouldLeave(cannonTiles = 7.1, wound01 = 0.0, advantaged = false))
    assert( ! CannonDiscipline.shouldLeave(cannonTiles = 7.3, wound01 = 0.0, advantaged = false))
    assert( ! CannonDiscipline.shouldLeave(cannonTiles = 0.0, wound01 = 1.0, advantaged = true))
  }

  test("covered chases are declined without +50%") {
    // Owner order, BetaStar grind: an even fight under a live cannon
    // is a donation, not a duel - the gun casts the deciding vote.
    assert(CannonDiscipline.coveredChase(isDragoon = true, targetCovered = true, advantaged = false))
    assert( ! CannonDiscipline.coveredChase(isDragoon = true, targetCovered = true, advantaged = true))
    assert( ! CannonDiscipline.coveredChase(isDragoon = true, targetCovered = false, advantaged = false))
    assert( ! CannonDiscipline.coveredChase(isDragoon = false, targetCovered = true, advantaged = false))
  }

  test("cannons wait for +50%, free shots stay legal") {
    assert(CannonDiscipline.attackAdvantageScore == 150.0)
    assert(CannonDiscipline.advantaged(150.0))
    assert( ! CannonDiscipline.advantaged(149.9))
    assert(CannonDiscipline.mayPickCannon(isCannon = false, advantaged = false, inOurRange = false))
    assert( ! CannonDiscipline.mayPickCannon(isCannon = true, advantaged = false, inOurRange = false))
    assert(CannonDiscipline.mayPickCannon(isCannon = true, advantaged = true, inOurRange = false))
    assert(CannonDiscipline.mayPickCannon(isCannon = true, advantaged = false, inOurRange = true))
  }
}
