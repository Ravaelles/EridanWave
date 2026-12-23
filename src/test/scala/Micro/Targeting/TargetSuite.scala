package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class TargetSuite extends AnyFunSuite {

  test("overlords are shot only in range with no combat enemy near") {
    assert(OverlordSnipe.combatNearTiles == 8.0)
    // lone overlord in range: still dies
    assert(OverlordSnipe.allowed(overlordInRange = true, combatNear = false))
    // overlord out of range: never chased for its own sake
    assert( ! OverlordSnipe.allowed(overlordInRange = false, combatNear = false))
    assert( ! OverlordSnipe.allowed(overlordInRange = false, combatNear = true))
    // a combat enemy within eight tiles outranks the overlord
    assert( ! OverlordSnipe.allowed(overlordInRange = true, combatNear = true))
  }

  test("overlord suppressor range is eight edge tiles, inclusive") {
    assert(OverlordSnipe.withinSuppressorTiles(distPx = OverlordSnipe.combatNearTiles * 32.0))
    assert(OverlordSnipe.withinSuppressorTiles(distPx = 0.0))
    assert( ! OverlordSnipe.withinSuppressorTiles(distPx = OverlordSnipe.combatNearTiles * 32.0 + 1.0))
  }

  test("point-blank static defense outranks workers only inside two tiles") {
    assert(Target.pointBlankDefenseTiles == 2.0)
    assert(Target.pointBlankDefense(distPx = 63.0, isStaticDefense = true))
    assert(Target.pointBlankDefense(distPx = 0.0, isStaticDefense = true))
    assert( ! Target.pointBlankDefense(distPx = 64.0, isStaticDefense = true))
    assert( ! Target.pointBlankDefense(distPx = 10.0, isStaticDefense = false))
  }
}
