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
    // Hysteresis (owner order 2027-01-01, superseding the
    // 2026-12-31 line): once pressuring, the scout does not
    // stop while totalHp holds at thirty-four or more - only
    // below that does it stand down and resume scouting.
    assert(ScoutPressureDepot.exitMinTotalHp == 34)
    assert(applies(totalHp = 34, latched = true))
    assert(applies(totalHp = 35, latched = true))
    assert( ! applies(totalHp = 33, latched = true))
    assert( ! applies(totalHp = 20))
    assert( ! applies(totalHp = 34, wallNear = false, latched = true))
    assert( ! applies(totalHp = 34, isScoutWorker = false, latched = true))
  }
}
