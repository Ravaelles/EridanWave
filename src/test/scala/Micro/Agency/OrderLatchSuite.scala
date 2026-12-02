package Micro.Agency

import org.scalatest.funsuite.AnyFunSuite

class OrderLatchSuite extends AnyFunSuite {

  test("the latch window is the flap window, one number") {
    assert(OrderLatch.flapWindowFrames == Debugging.FlapLedger.gapFrames)
  }

  test("a fresh go keeps the door through the window") {
    assert(OrderLatch.holdsGo(0))
    assert(OrderLatch.holdsGo(OrderLatch.flapWindowFrames))
    assert( ! OrderLatch.holdsGo(OrderLatch.flapWindowFrames + 1))
  }

  test("the go releases on arrival, contact, stuck or retreat") {
    assert(OrderLatch.releasesGo(arrived = true, enemyInRange = false, stuck = false, retreating = false))
    assert(OrderLatch.releasesGo(arrived = false, enemyInRange = true, stuck = false, retreating = false))
    assert(OrderLatch.releasesGo(arrived = false, enemyInRange = false, stuck = true, retreating = false))
    assert(OrderLatch.releasesGo(arrived = false, enemyInRange = false, stuck = false, retreating = true))
    assert( ! OrderLatch.releasesGo(arrived = false, enemyInRange = false, stuck = false, retreating = false))
  }

  test("holds issue while moving, or arrived with a hittable foe, spaced past five") {
    assert(OrderLatch.holdSpacingFrames == 5)
    assert(OrderLatch.allowsHold(wasMoving = true, arrived = false, enemyInRange = false, framesSinceStand = 6))
    assert(OrderLatch.allowsHold(wasMoving = false, arrived = true, enemyInRange = true, framesSinceStand = 6))
    assert( ! OrderLatch.allowsHold(wasMoving = false, arrived = false, enemyInRange = false, framesSinceStand = 100))
    assert( ! OrderLatch.allowsHold(wasMoving = false, arrived = true, enemyInRange = false, framesSinceStand = 100))
    assert( ! OrderLatch.allowsHold(wasMoving = false, arrived = false, enemyInRange = true, framesSinceStand = 100))
    assert( ! OrderLatch.allowsHold(wasMoving = true, arrived = false, enemyInRange = false, framesSinceStand = 5))
    assert( ! OrderLatch.allowsHold(wasMoving = false, arrived = true, enemyInRange = true, framesSinceStand = 0))
  }

  test("attacks re-issue only at a true firing solution") {
    assert(OrderLatch.allowsAttack(geometricallyInRange = true, gunReady = true))
    assert( ! OrderLatch.allowsAttack(geometricallyInRange = false, gunReady = true))
    assert( ! OrderLatch.allowsAttack(geometricallyInRange = true, gunReady = false))
    assert( ! OrderLatch.allowsAttack(geometricallyInRange = false, gunReady = false))
  }

  test("every duel door maps to exactly one order kind") {
    assert(OrderLatch.kindOf(OrderIssuer.MoveStep) == Some(Debugging.FlapLedger.MoveKind))
    assert(OrderLatch.kindOf(OrderIssuer.MoveAttackMove) == Some(Debugging.FlapLedger.AttackMoveKind))
    assert(OrderLatch.kindOf(OrderIssuer.MovePatrol) == Some(Debugging.FlapLedger.MoveKind))
    assert(OrderLatch.kindOf(OrderIssuer.MoveStop) == Some(Debugging.FlapLedger.HoldKind))
    assert(OrderLatch.kindOf(OrderIssuer.MoveHold) == Some(Debugging.FlapLedger.HoldKind))
    assert(OrderLatch.kindOf(OrderIssuer.EngageAttack) == Some(Debugging.FlapLedger.AttackKind))
  }

  test("non-duel doors bypass the latch") {
    assert(OrderLatch.kindOf(OrderIssuer.WorkGather).isEmpty)
    assert(OrderLatch.kindOf(OrderIssuer.EngageTech).isEmpty)
    assert(OrderLatch.kindOf(OrderIssuer.TransportUnload).isEmpty)
  }
}
