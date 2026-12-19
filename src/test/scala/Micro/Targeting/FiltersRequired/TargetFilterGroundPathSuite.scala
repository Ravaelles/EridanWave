package Micro.Targeting.FiltersRequired

import org.scalatest.funsuite.AnyFunSuite

class TargetFilterGroundPathSuite extends AnyFunSuite {

  test("on UMS maps a land unit acquires only reachable targets") {
    // Owner order (UMS endgame): sealed pockets must not pin the
    // army at the barrier while reachable enemies live.
    assert(TargetFilterGroundPath.mayAcquire(umsMode = true, airborne = false, targetFlying = false, reachable = true))
    assert( ! TargetFilterGroundPath.mayAcquire(umsMode = true, airborne = false, targetFlying = false, reachable = false))
  }

  test("flying hulls, loaded cargo and air targets are exempt") {
    assert(TargetFilterGroundPath.mayAcquire(umsMode = true, airborne = true, targetFlying = false, reachable = false))
    assert(TargetFilterGroundPath.mayAcquire(umsMode = true, airborne = false, targetFlying = true, reachable = false))
  }

  test("non-UMS maps are exempt (ladder geography owns reachability)") {
    assert(TargetFilterGroundPath.mayAcquire(umsMode = false, airborne = false, targetFlying = false, reachable = false))
  }

  test("the path read stays lazy when the gate does not apply") {
    var evaluated = false
    TargetFilterGroundPath.mayAcquire(umsMode = false, airborne = false, targetFlying = false, reachable = { evaluated = true; false })
    assert( ! evaluated)
    TargetFilterGroundPath.mayAcquire(umsMode = true, airborne = true, targetFlying = false, reachable = { evaluated = true; false })
    assert( ! evaluated)
  }
}
