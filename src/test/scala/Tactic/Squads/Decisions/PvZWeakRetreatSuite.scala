package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class PvZWeakRetreatSuite extends AnyFunSuite {

  test("a weak PvZ handful without dragoons retreats unless it stands at home") {
    // Owner order: at most one Dragoon, below 190 skim and a dozen
    // warriors the line walks home instead of trading in the open -
    // inside six tiles of one of our buildings it defends where it
    // stands instead.
    assert(PvZWeakRetreat.maxDragoons == 1)
    assert(PvZWeakRetreat.weakArmyUnits == 190.0)
    assert(PvZWeakRetreat.maxWarriors == 12)
    assert(PvZWeakRetreat.homeTiles == 6.0)
    assert(PvZWeakRetreat.sunkenRetreatTiles == 15.0)
    assert(PvZWeakRetreat.sunkenNear(15.0))
    assert( ! PvZWeakRetreat.sunkenNear(15.1))
    assert(PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 0, armyUnits = 0.0, warriors = 0, nearestHomeTiles = 100.0, nearestSunkenTiles = 15.0))
    assert(PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 1, armyUnits = 189.9, warriors = 11, nearestHomeTiles = 6.01, nearestSunkenTiles = 0.0))
    assert( ! PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 1, armyUnits = 189.9, warriors = 11, nearestHomeTiles = 6.01, nearestSunkenTiles = 15.1))
    assert( ! PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 0, armyUnits = 0.0, warriors = 0, nearestHomeTiles = 100.0, nearestSunkenTiles = Double.PositiveInfinity))
    assert( ! PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 1, armyUnits = 189.9, warriors = 11, nearestHomeTiles = 6.0, nearestSunkenTiles = 0.0))
    assert( ! PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 1, armyUnits = 189.9, warriors = 11, nearestHomeTiles = 0.0, nearestSunkenTiles = 0.0))
    assert( ! PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 2, armyUnits = 0.0, warriors = 0, nearestHomeTiles = 100.0, nearestSunkenTiles = 0.0))
    assert( ! PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 0, armyUnits = 190.0, warriors = 0, nearestHomeTiles = 100.0, nearestSunkenTiles = 0.0))
    assert( ! PvZWeakRetreat.shouldRetreat(enemyIsZerg = true, dragoons = 0, armyUnits = 0.0, warriors = 12, nearestHomeTiles = 100.0, nearestSunkenTiles = 0.0))
    assert( ! PvZWeakRetreat.shouldRetreat(enemyIsZerg = false, dragoons = 0, armyUnits = 0.0, warriors = 0, nearestHomeTiles = 100.0, nearestSunkenTiles = 0.0))
  }

  test("a weak outgunned handful retreats unconditionally, no shadow or home gate") {
    // Owner order: below ten hulls at or below one-seventy global with
    // a halved-or-worse local duel the line walks home, no questions
    // asked - no sunken shadow, no home gate, no dragoon census.
    assert(PvZWeakRetreat.forceMaxWarriors == 10)
    assert(PvZWeakRetreat.forceWeakArmyUnits == 170.0)
    assert(PvZWeakRetreat.forceWeakLocalUnits == 50.0)
    assert(PvZWeakRetreat.shouldForceRetreat(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 170.0, localScore = 50.0))
    assert(PvZWeakRetreat.shouldForceRetreat(enemyIsZerg = true, ourWarriors = 0, armyUnitsScore = 0.0, localScore = 0.0))
    assert( ! PvZWeakRetreat.shouldForceRetreat(enemyIsZerg = false, ourWarriors = 9, armyUnitsScore = 170.0, localScore = 50.0))
    assert( ! PvZWeakRetreat.shouldForceRetreat(enemyIsZerg = true, ourWarriors = 10, armyUnitsScore = 170.0, localScore = 50.0))
    assert( ! PvZWeakRetreat.shouldForceRetreat(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 170.1, localScore = 50.0))
    assert( ! PvZWeakRetreat.shouldForceRetreat(enemyIsZerg = true, ourWarriors = 9, armyUnitsScore = 170.0, localScore = 50.1))
  }
}
