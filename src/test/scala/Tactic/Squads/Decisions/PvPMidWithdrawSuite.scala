package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class PvPMidWithdrawSuite extends AnyFunSuite {

  test("a weak handful past the middle choke walks home, nothing else does") {
    // Owner order: at most twelve hulls at or below one-forty skim walk
    // home instead of donating past the point of no return.
    assert(PvPMidWithdraw.maxWarriors == 12)
    assert(PvPMidWithdraw.weakArmyUnits == 140.0)
    assert(PvPMidWithdraw.pastChoke(distMainTiles = 30.0, chokeMainTiles = 20.0))
    assert( ! PvPMidWithdraw.pastChoke(distMainTiles = 20.0, chokeMainTiles = 20.0))
    assert( ! PvPMidWithdraw.pastChoke(distMainTiles = 10.0, chokeMainTiles = 20.0))
    assert(PvPMidWithdraw.shouldWithdraw(enemyIsProtoss = true, ourWarriors = 12, armyUnitsScore = 140.0, pastChoke = true))
    assert(PvPMidWithdraw.shouldWithdraw(enemyIsProtoss = true, ourWarriors = 0, armyUnitsScore = 0.0, pastChoke = true))
    assert( ! PvPMidWithdraw.shouldWithdraw(enemyIsProtoss = false, ourWarriors = 12, armyUnitsScore = 140.0, pastChoke = true))
    assert( ! PvPMidWithdraw.shouldWithdraw(enemyIsProtoss = true, ourWarriors = 13, armyUnitsScore = 140.0, pastChoke = true))
    assert( ! PvPMidWithdraw.shouldWithdraw(enemyIsProtoss = true, ourWarriors = 12, armyUnitsScore = 140.1, pastChoke = true))
    assert( ! PvPMidWithdraw.shouldWithdraw(enemyIsProtoss = true, ourWarriors = 12, armyUnitsScore = 140.0, pastChoke = false))
  }
}
