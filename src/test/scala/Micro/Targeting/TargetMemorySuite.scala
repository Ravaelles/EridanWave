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

  test("an in-range hittable incumbent sticks through the grind (10Zeal_v_Lings)") {
    // Owner order: re-picking the pack chew or the ladder every few
    // frames trades volleys for turns (142 target changes per grind).
    // Dead, fogged, unhittable or out-of-range targets release exactly
    // like before; only the live in-range hold changes hands.
    assert(Target.keepsIncumbent(targetAlive = true, targetVisible = true, canHit = true, inRange = true))
    assert( ! Target.keepsIncumbent(targetAlive = false, targetVisible = true, canHit = true, inRange = true))
    assert( ! Target.keepsIncumbent(targetAlive = true, targetVisible = false, canHit = true, inRange = true))
    assert( ! Target.keepsIncumbent(targetAlive = true, targetVisible = true, canHit = false, inRange = true))
    assert( ! Target.keepsIncumbent(targetAlive = true, targetVisible = true, canHit = true, inRange = false))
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
