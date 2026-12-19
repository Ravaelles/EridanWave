package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class ZealotDragoonSupportSuite extends AnyFunSuite {

  test("a zealot far from dragoons keeps its own duel") {
    assert( ! ZealotDragoonSupport.supportsDragoon(1.5))
    assert( ! ZealotDragoonSupport.supportsDragoon(6.0))
  }

  test("a zealot glued to the dragoons supports them") {
    assert(ZealotDragoonSupport.supportRadiusTiles == 1.5)
    assert(ZealotDragoonSupport.supportsDragoon(0.0))
    assert(ZealotDragoonSupport.supportsDragoon(1.4))
  }

  test("support picks the ground enemy nearest the nearest dragoon") {
    val enemies = Seq(
      ZealotDragoonSupport.Mark(1, 10.0, isGround = true),
      ZealotDragoonSupport.Mark(2, 3.0, isGround = true),
      ZealotDragoonSupport.Mark(3, 1.0, isGround = false))
    assert(ZealotDragoonSupport.pickEnemy(enemies).contains(2))
  }

  test("support ignores air even when closest to the dragoon") {
    val enemies = Seq(
      ZealotDragoonSupport.Mark(1, 1.0, isGround = false),
      ZealotDragoonSupport.Mark(2, 5.0, isGround = true))
    assert(ZealotDragoonSupport.pickEnemy(enemies).contains(2))
  }

  test("support holds fire with no ground enemy for the dragoon") {
    val enemies = Seq(ZealotDragoonSupport.Mark(1, 1.0, isGround = false))
    assert(ZealotDragoonSupport.pickEnemy(enemies).isEmpty)
    assert(ZealotDragoonSupport.pickEnemy(Seq.empty).isEmpty)
  }

  test("a blade in contact chews its own fight, never the dragoon's") {
    assert(ZealotDragoonSupport.defersToContact(hasHittableInRange = true))
    assert( ! ZealotDragoonSupport.defersToContact(hasHittableInRange = false))
  }

  test("no support while the line retreats") {
    // Owner order (BetaStar f14137): during a retreat the support
    // pick never executes - a blade chasing the dragoon's fight
    // instead of running kills the hulls trying to get out.
    assert( ! ZealotDragoonSupport.maySupport(retreating = true))
    assert(ZealotDragoonSupport.maySupport(retreating = false))
  }
}
