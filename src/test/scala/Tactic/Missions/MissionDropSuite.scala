package Tactic.Missions

import org.scalatest.funsuite.AnyFunSuite

class MissionDropSuite extends AnyFunSuite {

  test("evacuate passenger behavior only runs under a nearby enemy combat unit (owner order 2026-12-28)") {
    // PurpleWave trace: a Reaver stood in ActionEvacuatePassenger
    // until game end. With no enemy combat unit inside fifteen
    // tiles the behavior does not run at all - the passenger
    // returns to normal intent instead of boarding limbo.
    assert(MissionDrop.evacuateThreatTiles == 15.0)
    assert(MissionDrop.evacuateApplies(nearestEnemyCombatTiles = 15.0))
    assert(MissionDrop.evacuateApplies(nearestEnemyCombatTiles = 0.0))
    assert( ! MissionDrop.evacuateApplies(nearestEnemyCombatTiles = 15.1))
    assert( ! MissionDrop.evacuateApplies(nearestEnemyCombatTiles = Double.PositiveInfinity))
  }

  test("boarding decision: only a dead or missing transport sends the evacuee walking home (review fix)") {
    // Selected pickup always boards; assembling always waits;
    // evacuate with a live (busy) shuttle waits for sequential
    // pickup; evacuate with no live transport walks home.
    assert(MissionDrop.boardAction(selectedPickup = true, assembling = false, transportAlive = true) == "Board")
    assert(MissionDrop.boardAction(selectedPickup = true, assembling = true, transportAlive = false) == "Board")
    assert(MissionDrop.boardAction(selectedPickup = false, assembling = true, transportAlive = false) == "Wait")
    assert(MissionDrop.boardAction(selectedPickup = false, assembling = false, transportAlive = true) == "Wait")
    assert(MissionDrop.boardAction(selectedPickup = false, assembling = false, transportAlive = false) == "WalkHome")
  }

  test("a passenger only waits when its shuttle is at boarding reach (owner order 2026-12-28)") {
    // While no shuttle sits within two tiles the evacuee walks
    // home on foot instead of standing; at boarding reach the
    // old wait/stop behavior stands.
    assert(MissionDrop.evacuateShuttleTiles == 2.0)
    assert(MissionDrop.shuttleAtBoardingReach(shuttleDistTiles = 2.0))
    assert(MissionDrop.shuttleAtBoardingReach(shuttleDistTiles = 0.0))
    assert( ! MissionDrop.shuttleAtBoardingReach(shuttleDistTiles = 2.1))
    assert( ! MissionDrop.shuttleAtBoardingReach(shuttleDistTiles = Double.PositiveInfinity))
  }
}
