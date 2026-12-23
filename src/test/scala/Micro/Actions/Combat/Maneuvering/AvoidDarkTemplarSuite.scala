package Micro.Actions.Combat.Maneuvering

import org.scalatest.funsuite.AnyFunSuite

class AvoidDarkTemplarSuite extends AnyFunSuite {

  test("workers dodge at the dedicated leg's berth, not a tile wider than the pack") {
    // Owner order 2026-12-23: the worker berth drops by a third
    // (5.5 -> 3.5, matching WorkerAvoidDT's own radius, so the
    // unseen-blade effective radius falls 6.0 -> 4.0): a blade must
    // actually close on the line before miners scatter.
    assert(AvoidDarkTemplar.avoidTilesFor(isWorker = true) == 3.5)
    assert(AvoidDarkTemplar.avoidTilesFor(isWorker = false) == 4.0)
    assert(AvoidDarkTemplar.avoidTiles == 4.0)
    assert(AvoidDarkTemplar.workerAvoidTiles == 3.5)
    assert(AvoidDarkTemplar.avoidTilesFor(isWorker = true) + AvoidDarkTemplar.unseenBonusTiles == 4.0)
  }

  test("dragoon berth is narrow against a turned back, wide plus wound bonus against a facing blade") {
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = true, woundBonusTiles = 0.0) == 3.0)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = true, woundBonusTiles = 1.5) == 3.0)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = false, woundBonusTiles = 0.0) == 4.5)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = false, woundBonusTiles = 1.5) == 6.0)
    assert(AvoidDarkTemplar.backShownTiles == 3.0)
    assert(AvoidDarkTemplar.dragoonBaseTiles == 4.5)
  }

  test("detected blades are answered only by workers, marked hulls, or slow guns - zealots never") {
    assert(AvoidDarkTemplar.answersDetected(isWorker = true, isZealot = false, totalHp = 200, cooldownLeft = 0))
    assert( ! AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = true, totalHp = 200, cooldownLeft = 0))
    assert( ! AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = true, totalHp = 10, cooldownLeft = 40))
    assert(AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 100, cooldownLeft = 0))
    assert( ! AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 101, cooldownLeft = 0))
    assert(AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 200, cooldownLeft = 7))
    assert( ! AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 200, cooldownLeft = 6))
  }

  test("undetected blades are never fightable, detected ones are") {
    assert( ! AvoidDarkTemplar.fightableBlade(detected = false))
    assert(AvoidDarkTemplar.fightableBlade(detected = true))
    assert(AvoidDarkTemplar.unseenBonusTiles == 0.5)
    assert(AvoidDarkTemplar.fleeTiles == 10.0)
  }
}
