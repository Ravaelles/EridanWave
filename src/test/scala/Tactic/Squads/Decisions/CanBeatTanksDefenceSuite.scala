package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class CanBeatTanksDefenceSuite extends AnyFunSuite {

  test("the army attacks tanks maxed, never small") {
    assert(CanBeatTanksDefence.supplyReady(160))
    assert(CanBeatTanksDefence.supplyReady(400))
    assert( ! CanBeatTanksDefence.supplyReady(159))
    assert( ! CanBeatTanksDefence.supplyReady(0))
  }

  test("shells own the push inside siege reach plus the window") {
    assert(CanBeatTanksDefence.tanksNear(0.0))
    assert(CanBeatTanksDefence.tanksNear(24.0))
    assert( ! CanBeatTanksDefence.tanksNear(24.01))
    assert( ! CanBeatTanksDefence.tanksNear(Double.PositiveInfinity))
  }

  test("only an explicit battle order forces the guns") {
    assert(CanBeatTanksDefence.forcedToFight(tankVerdictFight = true, missionCommitted = false, yolo = false))
    assert(CanBeatTanksDefence.forcedToFight(tankVerdictFight = false, missionCommitted = true, yolo = false))
    assert(CanBeatTanksDefence.forcedToFight(tankVerdictFight = false, missionCommitted = false, yolo = true))
    assert( ! CanBeatTanksDefence.forcedToFight(tankVerdictFight = false, missionCommitted = false, yolo = false))
  }

  test("forced fights go, gunless ground proceeds, small armies hold") {
    assert(CanBeatTanksDefence.check(supplyUsed200 = 0, forcedFight = true, artilleryTiles = 0.0, dragoons = 0, tanks = 0, localAssault = false))
    assert(CanBeatTanksDefence.check(supplyUsed200 = 0, forcedFight = false, artilleryTiles = Double.PositiveInfinity, dragoons = 0, tanks = 0, localAssault = false))
    assert(CanBeatTanksDefence.check(supplyUsed200 = 0, forcedFight = false, artilleryTiles = 24.01, dragoons = 0, tanks = 0, localAssault = false))
    assert(CanBeatTanksDefence.check(supplyUsed200 = 160, forcedFight = false, artilleryTiles = 0.0, dragoons = 0, tanks = 0, localAssault = false))
    assert( ! CanBeatTanksDefence.check(supplyUsed200 = 159, forcedFight = false, artilleryTiles = 0.0, dragoons = 0, tanks = 0, localAssault = false))
    assert( ! CanBeatTanksDefence.check(supplyUsed200 = 159, forcedFight = false, artilleryTiles = 24.0, dragoons = 0, tanks = 0, localAssault = false))
  }

  test("a dragoon ball that survives the approach breaks the line even small") {
    assert(CanBeatTanksDefence.check(supplyUsed200 = 0, forcedFight = false, artilleryTiles = 10.0, dragoons = 16, tanks = 6, localAssault = false))
    assert( ! CanBeatTanksDefence.check(supplyUsed200 = 0, forcedFight = false, artilleryTiles = 10.0, dragoons = 8, tanks = 6, localAssault = false))
  }

  test("a local 1.5-to-1 assault goes through even small") {
    assert(CanBeatTanksDefence.check(supplyUsed200 = 0, forcedFight = false, artilleryTiles = 6.0, dragoons = 0, tanks = 2, localAssault = true))
    assert( ! CanBeatTanksDefence.check(supplyUsed200 = 0, forcedFight = false, artilleryTiles = 6.0, dragoons = 0, tanks = 2, localAssault = false))
  }
}
