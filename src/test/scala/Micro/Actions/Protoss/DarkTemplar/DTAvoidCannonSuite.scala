package Micro.Actions.Protoss.DarkTemplar

import org.scalatest.funsuite.AnyFunSuite

class DTAvoidCannonSuite extends AnyFunSuite {

  test("the keep-out edge grows with wounds: base plus wound bonus") {
    // Owner order (BetaStar double loss, f9805 series): remembered
    // completed cannons keep the blade outside the edge - the
    // army 7.3 floor plus margin, after blades kept breathing in
    // and out of the 7.3 edge on march momentum - latched until
    // past release. A wounded blade keeps a wound-scaled extra
    // berth: woundPercentBonus(0, 2.5) over the base edge, the
    // release edge growing with it.
    assert(DTAvoidCannon.keepOutTiles == 7.65)
    assert(DTAvoidCannon.releaseTiles == 8.0)
    assert(DTAvoidCannon.woundBonusMaxTiles == 2.5)
    assert(DTAvoidCannon.effectiveKeepOut(woundBonusTiles = 0.0) == 7.65)
    assert(DTAvoidCannon.effectiveKeepOut(woundBonusTiles = 2.5) == 10.15)
    assert(DTAvoidCannon.effectiveRelease(woundBonusTiles = 0.0) == 8.0)
    assert(DTAvoidCannon.effectiveRelease(woundBonusTiles = 2.5) == 10.5)
    assert(DTAvoidCannon.insideKeepOut(distTiles = 7.64, woundBonusTiles = 0.0))
    assert(DTAvoidCannon.insideKeepOut(distTiles = 0.0, woundBonusTiles = 0.0))
    assert( ! DTAvoidCannon.insideKeepOut(distTiles = 7.65, woundBonusTiles = 0.0))
    assert(DTAvoidCannon.insideKeepOut(distTiles = 10.14, woundBonusTiles = 2.5))
    assert( ! DTAvoidCannon.insideKeepOut(distTiles = 10.15, woundBonusTiles = 2.5))
    assert( ! DTAvoidCannon.insideKeepOut(distTiles = 12.0, woundBonusTiles = 0.0))
  }

  test("rooted at the ring, the blade eases a tenth tile out") {
    // Owner order: latched and unchanged for two frames, the
    // blade steps back 0.1 tiles instead of breathing on the
    // edge while the hunt recommits it inward.
    assert(DTAvoidCannon.stillStepTiles == 0.1)
    assert(DTAvoidCannon.stillFrames == 2)
    assert(DTAvoidCannon.stillEnough(0.0))
    assert( ! DTAvoidCannon.stillEnough(0.01))
  }

  test("the latch enters sharp at the edge and releases past eight") {
    DTAvoidCannon.reset()
    assert(DTAvoidCannon.avoidLatched(1, 7.29, woundBonusTiles = 0.0))
    assert(DTAvoidCannon.avoidLatched(1, 7.8, woundBonusTiles = 0.0))
    assert( ! DTAvoidCannon.avoidLatched(1, 8.01, woundBonusTiles = 0.0))
    assert( ! DTAvoidCannon.avoidLatched(2, 7.8, woundBonusTiles = 0.0))
    assert(DTAvoidCannon.avoidLatched(2, 5.0, woundBonusTiles = 0.0))
    // Wounded latch: entry and release both ride the bonus band.
    assert(DTAvoidCannon.avoidLatched(3, 9.0, woundBonusTiles = 2.5))
    assert(DTAvoidCannon.avoidLatched(3, 10.4, woundBonusTiles = 2.5))
    assert( ! DTAvoidCannon.avoidLatched(3, 10.51, woundBonusTiles = 2.5))
  }
}
