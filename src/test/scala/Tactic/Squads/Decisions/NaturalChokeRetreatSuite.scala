package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class NaturalChokeRetreatSuite extends AnyFunSuite {

  test("a handful facing Zerg inside the score falls back to the natural") {
    assert(NaturalChokeRetreat.maxWarriors == 10)
    assert(NaturalChokeRetreat.weakArmyUnits == 200.0)
    assert(NaturalChokeRetreat.foeNearTiles == 12.0)
    assert(NaturalChokeRetreat.shouldRetreat(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 199.9, nearestArmedTiles = 12.0))
    assert(NaturalChokeRetreat.shouldRetreat(enemyIsZerg = true, ourWarriors = 0, armyUnitsScore = 0.0, nearestArmedTiles = 0.0))
  }

  test("strong lines, other matchups and empty fields march as before") {
    assert( ! NaturalChokeRetreat.shouldRetreat(enemyIsZerg = false, ourWarriors = 9, armyUnitsScore = 199.9, nearestArmedTiles = 12.0))
    assert( ! NaturalChokeRetreat.shouldRetreat(enemyIsZerg = true, ourWarriors = 10, armyUnitsScore = 199.9, nearestArmedTiles = 12.0))
    assert( ! NaturalChokeRetreat.shouldRetreat(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 200.0, nearestArmedTiles = 12.0))
    assert( ! NaturalChokeRetreat.shouldRetreat(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 199.9, nearestArmedTiles = 12.01))
  }

  test("a weak handful holds home only under Sunken shadows") {
    // Owner order: the sightless hold fires only with a Sunken Colony
    // inside fifteen tiles - without one there is nothing to retreat
    // from and the line marches instead of sitting home blind.
    assert(NaturalChokeRetreat.sunkenRetreatTiles == 15.0)
    assert(NaturalChokeRetreat.sunkenNear(15.0))
    assert( ! NaturalChokeRetreat.sunkenNear(15.1))
    assert(NaturalChokeRetreat.shouldHoldHome(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 199.9, nearestSunkenTiles = 15.0))
    assert(NaturalChokeRetreat.shouldHoldHome(enemyIsZerg = true, ourWarriors = 0, armyUnitsScore = 0.0, nearestSunkenTiles = 0.0))
    assert( ! NaturalChokeRetreat.shouldHoldHome(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 199.9, nearestSunkenTiles = 15.1))
    assert( ! NaturalChokeRetreat.shouldHoldHome(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 199.9, nearestSunkenTiles = Double.PositiveInfinity))
    assert( ! NaturalChokeRetreat.shouldHoldHome(enemyIsZerg = false, ourWarriors = 9, armyUnitsScore = 199.9, nearestSunkenTiles = 0.0))
    assert( ! NaturalChokeRetreat.shouldHoldHome(enemyIsZerg = true, ourWarriors = 10, armyUnitsScore = 199.9, nearestSunkenTiles = 0.0))
    assert( ! NaturalChokeRetreat.shouldHoldHome(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 200.0, nearestSunkenTiles = 0.0))
  }
}
