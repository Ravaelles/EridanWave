package Micro.Actions.Combat.Decisioning.Formation

import org.scalatest.funsuite.AnyFunSuite

/**
 * Zealots behind goons: while no melee presses any squad Dragoon,
 * blades pulse with the line instead of parking - ahead of the
 * dragoon average they fall back, the rest advance. Exceptions:
 * blades ARE the army (seventy percent or more) or the pack
 * overmatches locally (twice as strong in twelve tiles).
 */
class ZealotsBehindGoonsSuite extends AnyFunSuite {

  test("melee inside 2.8 of any dragoon releases the pack to brawl") {
    assert(ZealotsBehindGoons.meleePressTiles == 2.8)
    assert(ZealotsBehindGoons.pressFree(Seq(false, false)))
    assert( ! ZealotsBehindGoons.pressFree(Seq(false, true)))
    assert( ! ZealotsBehindGoons.pressFree(Seq(true)))
    assert( ! ZealotsBehindGoons.pressFree(Seq.empty))
  }

  test("blades at seventy percent fight as the army") {
    assert(ZealotsBehindGoons.bladeMajority(blades = 7, warriors = 10))
    assert(ZealotsBehindGoons.bladeMajority(blades = 3, warriors = 3))
    assert( ! ZealotsBehindGoons.bladeMajority(blades = 6, warriors = 10))
    assert( ! ZealotsBehindGoons.bladeMajority(blades = 0, warriors = 0))
  }

  test("twice as strong locally trades, even money holds") {
    assert(ZealotsBehindGoons.outmatches(usSkim = 200.0, foeSkim = 100.0))
    assert(ZealotsBehindGoons.outmatches(usSkim = 300.0, foeSkim = 100.0))
    assert( ! ZealotsBehindGoons.outmatches(usSkim = 199.0, foeSkim = 100.0))
    assert( ! ZealotsBehindGoons.outmatches(usSkim = 100.0, foeSkim = 100.0))
    assert( ! ZealotsBehindGoons.outmatches(usSkim = 100.0, foeSkim = 0.0))
  }

  test("ahead of the dragoon average falls back, the rest advance") {
    assert( ! ZealotsBehindGoons.advancePast(ownTiles = 3.9, avgDragoonGapTiles = 4.0))
    assert(ZealotsBehindGoons.advancePast(ownTiles = 4.0, avgDragoonGapTiles = 4.0))
    assert(ZealotsBehindGoons.advancePast(ownTiles = 4.1, avgDragoonGapTiles = 4.0))
  }
}
