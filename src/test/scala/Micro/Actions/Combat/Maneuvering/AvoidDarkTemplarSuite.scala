package Micro.Actions.Combat.Maneuvering

import org.scalatest.funsuite.AnyFunSuite

class AvoidDarkTemplarSuite extends AnyFunSuite {

  test("only a detected blade is fought; undetected is unseen ground") {
    // Owner order (Steamhammer f10619): units must only fight
    // VISIBLE (detected) Dark Templars - a blade in sight but
    // undetected is unseen kill ground for AvoidDarkTemplar,
    // zealots included (the visible/invisible split misread
    // BWAPI sight-range as fightable).
    assert(AvoidDarkTemplar.fightableBlade(detected = true))
    assert( ! AvoidDarkTemplar.fightableBlade(detected = false))
  }

  test("the unseen dodge stands half a tile wider") {
    // Owner order: allowed distance from an invisible blade
    // grows by half a tile on every hull class.
    assert(AvoidDarkTemplar.unseenBonusTiles == 0.5)
    assert(AvoidDarkTemplar.avoidTilesFor(isWorker = false) + AvoidDarkTemplar.unseenBonusTiles == 4.5)
    assert(AvoidDarkTemplar.avoidTilesFor(isWorker = true) + AvoidDarkTemplar.unseenBonusTiles == 6.0)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = true, woundBonusTiles = 0.0) + AvoidDarkTemplar.unseenBonusTiles == 3.5)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = false, woundBonusTiles = 0.0) + AvoidDarkTemplar.unseenBonusTiles == 5.0)
  }
}
