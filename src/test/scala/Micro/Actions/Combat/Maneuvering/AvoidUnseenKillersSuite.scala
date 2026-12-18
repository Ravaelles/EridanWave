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

  test("base defense attacks a visible blade by the buildings on a cooling gun") {
    // Owner order (DefendBaseFromDT, BetaStar f8219 flap): a
    // visible enemy Templar inside four tiles of our buildings
    // is attacked by every warrior whose gun is cooling six-plus
    // frames - the same band the dodge used to flee on - instead
    // of formation dress trading frames while the blade works.
    assert(DefendBaseFromDT.buildingTiles == 4.0)
    assert(DefendBaseFromDT.cooldownFrames == 6)
    assert(DefendBaseFromDT.nearBuilding(edgeTiles = 3.99))
    assert( ! DefendBaseFromDT.nearBuilding(edgeTiles = 4.0))
    assert(DefendBaseFromDT.gunCooling(cooldownLeft = 6))
    assert(DefendBaseFromDT.gunCooling(cooldownLeft = 40))
    assert( ! DefendBaseFromDT.gunCooling(cooldownLeft = 5))
    assert(DefendBaseFromDT.shouldAttack(isWarrior = true, dtVisible = true, cooldownLeft = 6, edgeTilesToBuilding = 3.0))
    assert( ! DefendBaseFromDT.shouldAttack(isWarrior = false, dtVisible = true, cooldownLeft = 6, edgeTilesToBuilding = 3.0))
    assert( ! DefendBaseFromDT.shouldAttack(isWarrior = true, dtVisible = false, cooldownLeft = 6, edgeTilesToBuilding = 3.0))
    assert( ! DefendBaseFromDT.shouldAttack(isWarrior = true, dtVisible = true, cooldownLeft = 5, edgeTilesToBuilding = 3.0))
    assert( ! DefendBaseFromDT.shouldAttack(isWarrior = true, dtVisible = true, cooldownLeft = 6, edgeTilesToBuilding = 4.0))
  }
}
