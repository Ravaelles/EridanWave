package Tactic.Squads

import org.scalatest.funsuite.AnyFunSuite

class SquadAcePilotsSuite extends AnyFunSuite {

  test("hunt legs stand down only for AceChill: the fleet-inferior shelter holds") {
    assert(SquadAcePilots.chillActivity == "AceChill")
    assert( ! SquadAcePilots.huntAllowed(SquadAcePilots.chillActivity))
    // every other activity still hunts a known prey immediately
    assert(SquadAcePilots.huntAllowed("AceMonitor"))
    assert(SquadAcePilots.huntAllowed("AceHunt"))
    assert(SquadAcePilots.huntAllowed("AceAir2Air"))
    assert(SquadAcePilots.huntAllowed("AceHelpSquad"))
    assert(SquadAcePilots.huntAllowed("Bombing"))
    assert(SquadAcePilots.huntAllowed(""))
  }
}
