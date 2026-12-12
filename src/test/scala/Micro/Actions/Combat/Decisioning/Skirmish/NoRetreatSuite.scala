package Micro.Actions.Combat.Decisioning.Skirmish

import org.scalatest.funsuite.AnyFunSuite

class NoRetreatSuite extends AnyFunSuite {

  test("siege tanks inside eighteen tiles of the natural must die standing") {
    assert(NoRetreat.threatensNatural(18.0))
    assert(NoRetreat.threatensNatural(0.0))
    assert( ! NoRetreat.threatensNatural(18.01))
  }

  test("ten seconds in, UMS stops retreating without a target in range") {
    assert(NoRetreat.umsNoRetreatFrames == 240)
    assert(NoRetreat.umsEndgame(umsMode = true, frame = 240, hasTargetInRange = false))
    assert(NoRetreat.umsEndgame(umsMode = true, frame = 10000, hasTargetInRange = false))
    assert( ! NoRetreat.umsEndgame(umsMode = true, frame = 239, hasTargetInRange = false))
    assert( ! NoRetreat.umsEndgame(umsMode = true, frame = 10000, hasTargetInRange = true))
    assert( ! NoRetreat.umsEndgame(umsMode = false, frame = 10000, hasTargetInRange = false))
  }

  test("zealots press dragoon duels instead of walking home") {
    // Owner order: in PvP dragoon duels the blades engage while our
    // dragoons trade with theirs - a retreating blade donates the grind
    // while the pack fights shorthanded. Scouts keep scouting.
    assert(NoRetreat.zealotsPressDragoons(isZealot = true, vsProtoss = true, dragoonMateDueling = true, enemyDragoonsShown = true, isScout = false))
    assert( ! NoRetreat.zealotsPressDragoons(isZealot = true, vsProtoss = true, dragoonMateDueling = true, enemyDragoonsShown = true, isScout = true))
    assert( ! NoRetreat.zealotsPressDragoons(isZealot = false, vsProtoss = true, dragoonMateDueling = true, enemyDragoonsShown = true, isScout = false))
    assert( ! NoRetreat.zealotsPressDragoons(isZealot = true, vsProtoss = false, dragoonMateDueling = true, enemyDragoonsShown = true, isScout = false))
    assert( ! NoRetreat.zealotsPressDragoons(isZealot = true, vsProtoss = true, dragoonMateDueling = false, enemyDragoonsShown = true, isScout = false))
    assert( ! NoRetreat.zealotsPressDragoons(isZealot = true, vsProtoss = true, dragoonMateDueling = true, enemyDragoonsShown = false, isScout = false))
  }
}
