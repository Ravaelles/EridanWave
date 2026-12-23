package Micro.Actions.Protoss.Corsair

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BeCorsairSuite extends AnyFunSuite {

  test("a dying corsair turns at ten tiles, a fresh one skates at three") {
    assert(BeCorsair.fleeTurnTiles(healthFraction = 0.2) == 10.0)
    assert(BeCorsair.fleeTurnTiles(healthFraction = 0.34) == 10.0)
    assert(BeCorsair.fleeTurnTiles(healthFraction = 0.35) == 3.0)
    assert(BeCorsair.fleeTurnTiles(healthFraction = 0.9) == 3.0)
    assert(BeCorsair.fleeApplies(healthFraction = 0.2, nearestThreatTiles = 9.0))
    assert( ! BeCorsair.fleeApplies(healthFraction = 0.9, nearestThreatTiles = 9.0))
    assert(BeCorsair.fleeApplies(healthFraction = 0.9, nearestThreatTiles = 3.0))
  }

  test("flee focus is the centroid of the three nearest threats inside ten tiles") {
    val own = Pixel(0, 0)
    val foes = Seq(Pixel(320, 0), Pixel(0, 320), Pixel(-320, 0), Pixel(0, -320), Pixel(3200, 0))
    // four equidistant threats: the first three by distance (stable order) centroid
    assert(BeCorsair.fleeFocus(own, foes).contains(Pixel(0, 106)))
    // nothing inside ten tiles: no flee focus
    assert(BeCorsair.fleeFocus(own, Seq(Pixel(3200, 0))).isEmpty)
    assert(BeCorsair.fleeFocus(own, Seq.empty).isEmpty)
  }

  test("the overlord dance holds standoff only on long cooldown under spore cover") {
    assert(BeCorsair.danceCooldown == 11)
    // cooling long enough, far enough out, covered by a spore: dance
    assert(BeCorsair.shouldDance(cooldownLeft = 11, distTiles = 5.0, wound01 = 0.0, sporeCover = true))
    assert(BeCorsair.shouldDance(cooldownLeft = 30, distTiles = 4.0, wound01 = 0.5, sporeCover = true))
    // shot nearly ready: go kill instead of holding
    assert( ! BeCorsair.shouldDance(cooldownLeft = 10, distTiles = 5.0, wound01 = 0.0, sporeCover = true))
    // inside the dance ring: close, do not hold
    assert( ! BeCorsair.shouldDance(cooldownLeft = 30, distTiles = 2.9, wound01 = 0.0, sporeCover = true))
    // no spore cover: nothing to hold against, hunt runs it down
    assert( ! BeCorsair.shouldDance(cooldownLeft = 30, distTiles = 5.0, wound01 = 0.0, sporeCover = false))
  }

  test("a duel is on while cooling or within three seconds of the last shot") {
    assert(BeCorsair.dueling(cooldownLeft = 5, framesSinceAttack = 1000))
    assert(BeCorsair.dueling(cooldownLeft = 0, framesSinceAttack = 72))
    assert( ! BeCorsair.dueling(cooldownLeft = 0, framesSinceAttack = 73))
  }

  test("corsair spread keeps wings five tiles apart") {
    assert(BeCorsair.spreadMinTiles == 5.0)
  }

  test("relocate offset is deterministic per unit and six-second bucket") {
    // id 1, bucket 0, delta 12: dx=-12+(31%25)=-6, dy=-12+(57%25)=-5
    assert(BeCorsair.relocateOffset(id = 1, bucket = 0, delta = 12) == ((-6, -5)))
    // same unit, next bucket: smooth re-roll, still inside the delta box
    val (dx, dy) = BeCorsair.relocateOffset(id = 1, bucket = 1, delta = 12)
    assert(dx >= -12 && dx <= 12 && dy >= -12 && dy <= 12)
    assert(BeCorsair.relocateOffset(id = 1, bucket = 1, delta = 12) == ((dx, dy)))
  }

  test("spore clearance: overlords hugged by a spore colony are covered ground") {
    assert(BeCorsair.sporeClearTiles == 4.0)
    assert(BeCorsair.sporeClear(distToNearestSporeTiles = 4.0))
    assert(BeCorsair.sporeClear(distToNearestSporeTiles = 40.0))
    assert( ! BeCorsair.sporeClear(distToNearestSporeTiles = 3.9))
  }
}
