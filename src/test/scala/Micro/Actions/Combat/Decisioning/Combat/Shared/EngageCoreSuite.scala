package Micro.Actions.Combat.Decisioning.Combat.Shared

import org.scalatest.funsuite.AnyFunSuite

class EngageCoreSuite extends AnyFunSuite {

  test("the minimal engage reads shoot, chase, kite or pass off five reads") {
    // Minimal-core phase 1 (owner order): one decision for the
    // basic attack - loaded gun in reach shoots, a fleeing or
    // distant victim is chased, a cooling ranged hull in reach
    // delegates to KiteAway, no victim passes.
    import EngageCore.Move._
    assert(EngageCore.decide(hasTarget = false, inReach = false, gunLoaded = false, targetFleeing = false, rangedGround = true) == Pass)
    assert(EngageCore.decide(hasTarget = true, inReach = true, gunLoaded = true, targetFleeing = false, rangedGround = true) == Shoot)
    assert(EngageCore.decide(hasTarget = true, inReach = true, gunLoaded = true, targetFleeing = true, rangedGround = true) == Shoot)
    assert(EngageCore.decide(hasTarget = true, inReach = true, gunLoaded = false, targetFleeing = true, rangedGround = true) == Chase)
    assert(EngageCore.decide(hasTarget = true, inReach = true, gunLoaded = false, targetFleeing = false, rangedGround = true) == Kite)
    assert(EngageCore.decide(hasTarget = true, inReach = true, gunLoaded = false, targetFleeing = false, rangedGround = false) == Chase)
    assert(EngageCore.decide(hasTarget = true, inReach = false, gunLoaded = true, targetFleeing = false, rangedGround = true) == Chase)
    assert(EngageCore.decide(hasTarget = true, inReach = false, gunLoaded = false, targetFleeing = false, rangedGround = false) == Chase)
  }
}
