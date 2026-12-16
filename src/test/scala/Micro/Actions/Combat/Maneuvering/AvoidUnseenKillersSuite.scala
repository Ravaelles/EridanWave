package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class AvoidUnseenKillersSuite extends AnyFunSuite {

  test("the dodge starts inside the radius, never outside") {
    assert(AvoidUnseenKillers.shouldAvoid(7.99, 8.0))
    assert(AvoidUnseenKillers.shouldAvoid(0.0, 8.0))
    assert( ! AvoidUnseenKillers.shouldAvoid(8.0, 8.0))
    assert( ! AvoidUnseenKillers.shouldAvoid(20.0, 8.0))
  }

  test("the escape point sits straight away at the stride") {
    assert(AvoidUnseenKillers.awayFrom(Pixel(200, 200), Pixel(200, 100), 10.0) == Pixel(200, 200 + 320))
    assert(AvoidUnseenKillers.awayFrom(Pixel(200, 200), Pixel(100, 200), 10.0) == Pixel(200 + 320, 200))
  }

  test("lurkers keep a spine-length berth, templars a blade-length one") {
    assert(AvoidLurkers.avoidTiles == 8.0)
    assert(AvoidDarkTemplar.avoidTiles == 4.0)
    assert(AvoidDarkTemplar.workerAvoidTiles == 5.5)
    assert(AvoidDarkTemplar.avoidTilesFor(isWorker = true) == 5.5)
    assert(AvoidDarkTemplar.avoidTilesFor(isWorker = false) == 4.0)
  }

  test("dragoons grant a leaving blade three tiles, bleeding hulls up to 6.0") {
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = true, woundBonusTiles = 1.5) == 3.0)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = true, woundBonusTiles = 0.0) == 3.0)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = false, woundBonusTiles = 0.0) == 4.5)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = false, woundBonusTiles = 0.75) == 5.25)
    assert(AvoidDarkTemplar.avoidTilesDragoon(showingBack = false, woundBonusTiles = 1.5) == 6.0)
  }

  test("detected blades move everyone but zealots: workers always, others when marked or cooling") {
    assert(AvoidDarkTemplar.answersDetected(isWorker = true, isZealot = false, totalHp = 180, cooldownLeft = 0))
    assert(AvoidDarkTemplar.answersDetected(isWorker = true, isZealot = false, totalHp = 20, cooldownLeft = 0))
    assert( ! AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = true, totalHp = 180, cooldownLeft = 0))
    assert( ! AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = true, totalHp = 20, cooldownLeft = 30))
    assert(AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 100, cooldownLeft = 0))
    assert(AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 50, cooldownLeft = 0))
    assert(AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 180, cooldownLeft = 7))
    assert( ! AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 101, cooldownLeft = 0))
    assert( ! AvoidDarkTemplar.answersDetected(isWorker = false, isZealot = false, totalHp = 180, cooldownLeft = 6))
  }
}
