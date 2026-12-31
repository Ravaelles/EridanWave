package Micro.Actions.Scouting

import org.scalatest.funsuite.AnyFunSuite

class ScoutPressureDepotSuite extends AnyFunSuite {

  test("a healthy scout pressures the wall depot at the enemy main (owner order 2026-12-30)") {
    // Worker on Scout/Search meets a Terran wall-in (buildings
    // within five tiles of the enemy main choke): at totalHp 35+
    // it attacks the Supply Depot instead of walking the wall
    // off. Below the line the scout keeps scouting (and the
    // <=15 stand-down from the Scout HP gate still applies
    // upstream in Scout.allowed).
    def applies(isScoutWorker: Boolean = true, totalHp: Int = 35, wallNear: Boolean = true, depot: Boolean = true, latched: Boolean = false): Boolean =
      ScoutPressureDepot.scoutPressureApplies(isScoutWorker, totalHp, wallNear, depot, latched)
    assert(ScoutPressureDepot.minTotalHp == 35)
    assert(Micro.Targeting.PvTWallIn.wallRadiusTiles == 5.0) // shared wall definition
    assert(applies())
    assert(applies(totalHp = 180))
    assert( ! applies(totalHp = 34))
    assert( ! applies(totalHp = 15))
    assert( ! applies(isScoutWorker = false))
    assert( ! applies(wallNear = false))
    assert( ! applies(depot = false))
    // Hysteresis (owner order 2026-12-31, Iron trace: pressure
    // stopped after ~55s and the scout drove away - one marine
    // chip crossed the enter line on a 40hp pool): latched
    // pressure holds while the scout gate floor holds.
    assert(ScoutPressureDepot.exitMinTotalHp == 15)
    assert(applies(totalHp = 34, latched = true))
    assert(applies(totalHp = 16, latched = true))
    assert( ! applies(totalHp = 15, latched = true))
    assert( ! applies(totalHp = 20))
    assert( ! applies(totalHp = 20, wallNear = false, latched = true))
    assert( ! applies(totalHp = 20, isScoutWorker = false, latched = true))
  }
}
