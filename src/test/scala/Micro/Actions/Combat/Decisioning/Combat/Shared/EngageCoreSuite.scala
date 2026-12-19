package Micro.Actions.Combat.Decisioning.Combat.Shared

import org.scalatest.funsuite.AnyFunSuite

class EngageCoreSuite extends AnyFunSuite {

  private def decide(
      hasTarget: Boolean = true,
      inReach: Boolean = true,
      cooldownLeft: Int = 0,
      targetFleeing: Boolean = false,
      rangedGround: Boolean = true,
      isZealot: Boolean = false,
      wounded: Boolean = false,
      vsZerg: Boolean = false,
      targetMelee: Boolean = false,
      volleyBlocked: Boolean = false): EngageCore.Move =
    EngageCore.decide(hasTarget, inReach, cooldownLeft, targetFleeing, rangedGround, isZealot, wounded, vsZerg, targetMelee, volleyBlocked)

  test("the minimal engage reads shoot, chase, kite or pass off five reads") {
    // Minimal-core phase 1 (owner order): one decision for the
    // basic attack - loaded gun in reach shoots, a fleeing or
    // distant victim is chased, a cooling ranged hull in reach
    // delegates to KiteAway, no victim passes.
    import EngageCore.Move._
    assert(decide(hasTarget = false, inReach = false) == Pass)
    assert(decide(cooldownLeft = 0) == Shoot)
    assert(decide(cooldownLeft = 0, targetFleeing = true) == Shoot)
    assert(decide(cooldownLeft = 20, targetFleeing = true) == Chase)
    assert(decide(cooldownLeft = 20) == Kite)
    assert(decide(cooldownLeft = 20, rangedGround = false) == Chase)
    assert(decide(inReach = false, cooldownLeft = 0) == Chase)
    assert(decide(inReach = false, cooldownLeft = 20, rangedGround = false) == Chase)
  }

  test("a margin-blocked volley yields to the kite instead of spending") {
    // Review fix (PvT trade collapse after phase 2): a loaded
    // gun whose volley the margin veto blocks does not shoot -
    // the cooling-ranged read takes the frame (kite) instead,
    // restoring the pre-zoo volley discipline inside the core.
    import EngageCore.Move._
    assert(decide(cooldownLeft = 0, volleyBlocked = true) == Kite)
    assert(decide(cooldownLeft = 0, volleyBlocked = false) == Shoot)
    assert(decide(cooldownLeft = 0, volleyBlocked = true, rangedGround = false) == Chase)
  }

  test("an existing designation owns the pick over the nearest victim") {
    // Owner order (last EngageCore attempt, BetaStar sunken
    // mill): the target ladder and ZealotSupport already named
    // the victim this frame - the core executes on THAT pick
    // instead of re-choosing nearest every frame and fighting
    // both writers over the feet. No designation: nearest stands.
    assert(EngageCore.effectiveTarget(designatedId = Some(5), nearestId = Some(9)).contains(5))
    assert(EngageCore.effectiveTarget(designatedId = None, nearestId = Some(9)).contains(9))
    assert(EngageCore.effectiveTarget(designatedId = None, nearestId = None).isEmpty)
  }

  test("a wounded PvZ zealot on a cooling gun kites melee instead of trading") {
    // Owner order (Steamhammer lings): a wounded zealot facing
    // Zerg melee always kite-aways while its gun cools seven-plus
    // frames - healthy blades brawl, loaded blades swing first.
    import EngageCore.Move._
    assert(EngageCore.woundedBladeCooldownFrames == 7)
    assert(EngageCore.woundedZealotKites(isZealot = true, vsZerg = true, wounded = true, cooldownLeft = 7, targetMelee = true))
    assert(decide(cooldownLeft = 7, rangedGround = false, isZealot = true, wounded = true, vsZerg = true, targetMelee = true) == KiteBlade)
    assert(decide(cooldownLeft = 40, rangedGround = false, isZealot = true, wounded = true, vsZerg = true, targetMelee = true) == KiteBlade)
    // Loaded swing still spends first.
    assert(decide(cooldownLeft = 0, rangedGround = false, isZealot = true, wounded = true, vsZerg = true, targetMelee = true) == Shoot)
    // Nearly-ready gun (<7) holds the trade.
    assert(decide(cooldownLeft = 6, rangedGround = false, isZealot = true, wounded = true, vsZerg = true, targetMelee = true) == Chase)
    // Healthy blade brawls.
    assert(decide(cooldownLeft = 20, rangedGround = false, isZealot = true, wounded = false, vsZerg = true, targetMelee = true) == Chase)
    // Other matchups and ranged victims keep today's reads.
    assert(decide(cooldownLeft = 20, rangedGround = false, isZealot = true, wounded = true, vsZerg = false, targetMelee = true) == Chase)
    assert(decide(cooldownLeft = 20, rangedGround = false, isZealot = true, wounded = true, vsZerg = true, targetMelee = false) == Chase)
    assert(decide(cooldownLeft = 20, rangedGround = false, isZealot = false, wounded = true, vsZerg = true, targetMelee = true) == Chase)
  }
}
