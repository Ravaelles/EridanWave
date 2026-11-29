package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class SuicideAssaultSuite extends AnyFunSuite {

  test("the charge holds inside thirty land tiles") {
    assert(SuicideAssault.charging(0.0))
    assert(SuicideAssault.charging(30.0))
    assert( ! SuicideAssault.charging(30.01))
    assert( ! SuicideAssault.charging(200.0))
  }

  test("the assault holds inside fifteen tiles of the enemy main") {
    assert(SuicideAssault.assaulting(0.0))
    assert(SuicideAssault.assaulting(15.0))
    assert( ! SuicideAssault.assaulting(15.01))
    assert( ! SuicideAssault.assaulting(200.0))
  }

  test("release waits two tiles past both bands, one side out still holds") {
    assert(SuicideAssault.assaultReleaseTiles == 17.0)
    assert(SuicideAssault.chargeReleaseTiles == 32.0)
    assert(SuicideAssault.released(assaultTiles = 17.01, chargeTiles = 32.01))
    assert( ! SuicideAssault.released(assaultTiles = 17.0, chargeTiles = 32.01))
    assert( ! SuicideAssault.released(assaultTiles = 17.01, chargeTiles = 32.0))
    assert( ! SuicideAssault.released(assaultTiles = 0.0, chargeTiles = 0.0))
  }

  test("a locally outmatched pack abandons the mission instead of donating") {
    assert(SuicideAssault.abandonScore == 30.0)
    assert( ! SuicideAssault.overmatched(100.0, 100.0))
    assert( ! SuicideAssault.overmatched(30.0, 100.0))
    assert(SuicideAssault.overmatched(29.9, 100.0))
    assert(SuicideAssault.overmatched(0.0, 100.0))
    assert( ! SuicideAssault.overmatched(0.0, 0.0))
  }

  test("the mission re-arms past forty, never on the abandon edge") {
    assert(SuicideAssault.rearmScore == 40.0)
    assert(SuicideAssault.strongEnough(100.0, 100.0))
    assert(SuicideAssault.strongEnough(40.0, 100.0))
    assert( ! SuicideAssault.strongEnough(39.9, 100.0))
    assert( ! SuicideAssault.strongEnough(30.0, 100.0))
    assert(SuicideAssault.strongEnough(0.0, 0.0))
  }
}
