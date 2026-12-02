package Micro.Actions.Protoss.Zealot

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class ZealotLeashSuite extends AnyFunSuite {

  test("the leash holds at five and a half tiles") {
    assert(ZealotLeash.leashTiles == 5.5)
    assert( ! ZealotLeash.shouldRejoin(0.0))
    assert( ! ZealotLeash.shouldRejoin(5.5))
    assert(ZealotLeash.shouldRejoin(5.6))
    assert(ZealotLeash.shouldRejoin(20.0))
  }

  test("the release sits a full tile inside the leash") {
    assert(ZealotLeash.leashReleaseTiles == 4.5)
    assert(ZealotLeash.leashReleaseTiles < ZealotLeash.leashTiles)
  }

  test("minority blades hold a tight leash to their dragoon") {
    assert(ZealotLeash.tightShareMax == 0.75)
    assert(ZealotLeash.leashFor(0.0) == 3.8)
    assert(ZealotLeash.leashFor(0.5) == 3.8)
    assert(ZealotLeash.leashFor(0.74) == 3.8)
    assert(ZealotLeash.leashFor(0.75) == 5.5)
    assert(ZealotLeash.leashFor(1.0) == 5.5)
    assert(ZealotLeash.releaseFor(3.8) == 2.8)
    assert(ZealotLeash.releaseFor(5.5) == 4.5)
    assert( ! ZealotLeash.shouldRejoin(3.8, 3.8))
    assert(ZealotLeash.shouldRejoin(3.9, 3.8))
  }

  test("mustered terran guns glue the blades to them") {
    assert(ZealotLeash.escortLeashTiles == 0.5)
    assert(ZealotLeash.escortDragoons == 2)
    assert(ZealotLeash.leashFor(1.0, dragoons = 2, vsTerran = true) == 0.5)
    assert(ZealotLeash.leashFor(0.0, dragoons = 9, vsTerran = true) == 0.5)
    assert(ZealotLeash.leashFor(1.0, dragoons = 1, vsTerran = true) == 5.5)
    assert(ZealotLeash.leashFor(0.0, dragoons = 1, vsTerran = true) == 3.8)
    assert(ZealotLeash.leashFor(1.0, dragoons = 9, vsTerran = false) == 5.5)
    assert(ZealotLeash.leashFor(0.0, dragoons = 0, vsTerran = false) == 3.8)
    assert(ZealotLeash.releaseFor(ZealotLeash.escortLeashTiles) < 0.0)
    assert(ZealotLeash.shouldRejoin(0.6, ZealotLeash.escortLeashTiles))
  }

  test("mirrors glue the blades to their dragoon inside a tile") {
    // Owner order (ZDZD grind, watched game): zealots stand in Close
    // while blades chew them because the leash only owns the walk home -
    // in PvP they glue to the nearest dragoon inside 1.0 tiles and walk
    // down whatever the pack's guns already reach instead. Same band
    // shape as the escort: fired past the line, the release sits where
    // only touching hulls stand down.
    assert(ZealotLeash.pvpLeashTiles == 1.0)
    assert(ZealotLeash.leashFor(1.0, dragoons = 2, vsProtoss = true) == 1.0)
    assert(ZealotLeash.leashFor(0.0, dragoons = 9, vsProtoss = true) == 1.0)
    assert(ZealotLeash.leashFor(1.0, dragoons = 1, vsProtoss = true) == 1.0)
    assert(ZealotLeash.releaseFor(ZealotLeash.pvpLeashTiles) == 0.0)
    assert(ZealotLeash.shouldRejoin(1.1, ZealotLeash.pvpLeashTiles))
    assert( ! ZealotLeash.shouldRejoin(1.0, ZealotLeash.pvpLeashTiles))
  }

  test("mirrors break the screen for melee closing on the guns") {
    // Owner order (ZDZD grind, watched game): enemy melee inside 3 tiles
    // of any dragoon breaks the screen - blades attack instead of
    // holding behind the line while the pack's guns are already in
    // range. Buildings inside 7 tiles of a dragoon get chewed the same
    // way (static guns excepted - the veto owns those frames).
    assert(ZealotLeash.meleeTriggerTiles == 3.0)
    assert(ZealotLeash.breaksScreen(2.9))
    assert(ZealotLeash.breaksScreen(3.0))
    assert( ! ZealotLeash.breaksScreen(3.1))
    assert(ZealotLeash.structureChaseTiles == 7.0)
    assert(ZealotLeash.chasesStructure(7.0))
    assert( ! ZealotLeash.chasesStructure(7.1))
    assert(ZealotLeash.screenBehindTiles == 1.5)
    assert(ZealotLeash.screenSpot(Pixel(0, 0), Pixel(90, 0), 5.0) == Pixel(160, 0))
    assert(ZealotLeash.screenSpot(Pixel(0, 0), Pixel(0, 0), 5.0) == Pixel(0, 0))
    assert(ZealotLeash.screenSpot(Pixel(0, 0), Pixel(30, 40), 2.0) == Pixel(38, 51))
  }

  test("combat buildings inside eight tiles veto the leash") {
    // Walking zealots back to their dragoons through static guns
    // donates them - a Sunken or Cannon inside this band owns the
    // leash's frame, so the duel (or the hold) keeps it instead.
    assert(ZealotLeash.staticVetoTiles == 8.0)
    assert(ZealotLeash.staticVetoed(0.0))
    assert(ZealotLeash.staticVetoed(8.0))
    assert( ! ZealotLeash.staticVetoed(8.01))
    assert( ! ZealotLeash.staticVetoed(Double.PositiveInfinity))
  }
}
