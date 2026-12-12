package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class TargetMemorySuite extends AnyFunSuite {

  test("a visible target never drops, contact or not") {
    assert( ! Target.shouldDropMemory(targetVisible = true, otherHittableInRange = false))
    assert( ! Target.shouldDropMemory(targetVisible = true, otherHittableInRange = true))
  }

  test("a lone memory holds until a live contact appears") {
    assert( ! Target.shouldDropMemory(targetVisible = false, otherHittableInRange = false))
  }

  test("a live contact in range releases the memory") {
    assert(Target.shouldDropMemory(targetVisible = false, otherHittableInRange = true))
  }

  test("a fogged unit older than the horizon drops even with nothing else hittable") {
    // Owner order: parking on a ghost until timeout donates the game -
    // re-verification by approach owns those frames instead. Masonry
    // never expires: buildings do not move.
    assert(Target.memoryHorizonFrames == 360)
    assert(Target.memoryFresh(isBuilding = false, framesSinceSeen = 0))
    assert(Target.memoryFresh(isBuilding = false, framesSinceSeen = 360))
    assert( ! Target.memoryFresh(isBuilding = false, framesSinceSeen = 361))
    assert(Target.memoryFresh(isBuilding = true, framesSinceSeen = 100000))
    assert( ! Target.memoryExpired(isBuilding = false, framesSinceSeen = 360))
    assert(Target.memoryExpired(isBuilding = false, framesSinceSeen = 361))
    assert( ! Target.memoryExpired(isBuilding = true, framesSinceSeen = 100000))
  }

  test("a warrior holds only what it could hit, casters keep aiming") {
    assert(Target.holdsDuelTarget(isWarrior = true, canHitEvenDetected = true))
    assert( ! Target.holdsDuelTarget(isWarrior = true, canHitEvenDetected = false))
    assert(Target.holdsDuelTarget(isWarrior = false, canHitEvenDetected = false))
    assert(Target.holdsDuelTarget(isWarrior = false, canHitEvenDetected = true))
  }

  test("a fogged templar memory is never legal, everything else recalls") {
    assert( ! Target.visibleHpLegal(isDarkTemplar = true, targetVisible = false))
    assert(Target.visibleHpLegal(isDarkTemplar = true, targetVisible = true))
    assert(Target.visibleHpLegal(isDarkTemplar = false, targetVisible = false))
    assert(Target.visibleHpLegal(isDarkTemplar = false, targetVisible = true))
  }

  test("a lifted building releases whoever cannot hit air") {
    assert(Target.shouldDropLifted(isFlyingBuilding = true, canHitAir = false))
    assert( ! Target.shouldDropLifted(isFlyingBuilding = true, canHitAir = true))
    assert( ! Target.shouldDropLifted(isFlyingBuilding = false, canHitAir = false))
  }
}
