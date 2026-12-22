package ProxyBwapi.UnitTracking

import org.scalatest.funsuite.AnyFunSuite

class AliveEnemiesSuite extends AnyFunSuite {

  test("only alive, visible, non-chaff, not-doomed enemies are attackable") {
    // the attackable registry member
    assert(AliveEnemies.isValidTargetFlags(alive = true, visible = true, chaff = false, doomFramePassed = false))
    // dead (incl. tracker-buffer corpses)
    assert( ! AliveEnemies.isValidTargetFlags(alive = false, visible = true, chaff = false, doomFramePassed = false))
    // invisible / undetected (the BetaStar DT-vs-DT case)
    assert( ! AliveEnemies.isValidTargetFlags(alive = true, visible = false, chaff = false, doomFramePassed = false))
    // hatch chaff: larvae and eggs never enter, whatever else holds
    assert( ! AliveEnemies.isValidTargetFlags(alive = true, visible = true, chaff = true, doomFramePassed = false))
    // already past the predicted doom frame: will be dead this frame
    assert( ! AliveEnemies.isValidTargetFlags(alive = true, visible = true, chaff = false, doomFramePassed = true))
  }
}
