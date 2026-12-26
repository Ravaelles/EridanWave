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
}
