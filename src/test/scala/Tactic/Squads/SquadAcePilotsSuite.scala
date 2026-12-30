package Tactic.Squads

import org.scalatest.funsuite.AnyFunSuite

class SquadAcePilotsSuite extends AnyFunSuite {

  test("hunt legs run only under hunt activities (review fix M15)") {
    assert(SquadAcePilots.chillActivity == "AceChill")
    assert(SquadAcePilots.huntAllowed("AceHunt"))
    assert(SquadAcePilots.huntAllowed("AceExplore"))
    // Every tasked activity keeps its own squad tasking - hunt prey
    // picks must not shadow monitor/help/escort/air2air/bombing
    // intents, and AceChill shelters.
    assert( ! SquadAcePilots.huntAllowed(SquadAcePilots.chillActivity))
    assert( ! SquadAcePilots.huntAllowed("AceMonitor"))
    assert( ! SquadAcePilots.huntAllowed("AceAir2Air"))
    assert( ! SquadAcePilots.huntAllowed("AceHelpSquad"))
    assert( ! SquadAcePilots.huntAllowed("AceCloakDT"))
    assert( ! SquadAcePilots.huntAllowed("AceEscortDrop"))
    assert( ! SquadAcePilots.huntAllowed("Bombing"))
    assert( ! SquadAcePilots.huntAllowed(""))
  }

  test("chill ends when the live enemy air threat dies (owner order 2026-12-30)") {
    // Steamhammer trace GAME_08EBCA66: three Corsairs fled a
    // Scourge strike at f14574 and sat at the natural cannon in
    // AceChill/Follow for the remaining 20k frames - requireFleet
    // read shown-ever tech (an aged Spire) and hasFleet demanded
    // six hulls, so a three-Corsair fleet chilled forever. The
    // shelter now keys on LIVE threat parity only: no live
    // mutalisk/scourge/corsair threat, no chill; outnumbered
    // against live threat, shelter; parity or better, hunt.
    assert( ! SquadAcePilots.chillApplies(liveEnemyAceCount = 0, ownCount = 3))
    assert( ! SquadAcePilots.chillApplies(liveEnemyAceCount = 0, ownCount = 0))
    assert(SquadAcePilots.chillApplies(liveEnemyAceCount = 10, ownCount = 3))
    assert(SquadAcePilots.chillApplies(liveEnemyAceCount = 4, ownCount = 3))
    assert( ! SquadAcePilots.chillApplies(liveEnemyAceCount = 3, ownCount = 3))
    assert( ! SquadAcePilots.chillApplies(liveEnemyAceCount = 2, ownCount = 3))
    assert(SquadAcePilots.fleetSufficient(ownCount = 3, liveEnemyAceCount = 0))
    assert(SquadAcePilots.fleetSufficient(ownCount = 3, liveEnemyAceCount = 3))
    assert( ! SquadAcePilots.fleetSufficient(ownCount = 2, liveEnemyAceCount = 3))
  }
}
