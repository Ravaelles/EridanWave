package Micro.Actions.Combat.Maneuvering

import org.scalatest.funsuite.AnyFunSuite

class ReaverAlwaysAttackSuite extends AnyFunSuite {

  test("a loaded ready Reaver fires inside its wound-scaled band, even retreating (owner order 2026-12-27)") {
    assert(ReaverAlwaysAttackInRange.healthyShieldWoundMax == 30)
    assert(ReaverAlwaysAttackInRange.healthyRangeTiles == 7.9)
    assert(ReaverAlwaysAttackInRange.woundedRangeTiles == 7.5)
    def applies(isReaver: Boolean = true, cooldown: Int = 0, scarabs: Int = 6, wound: Int = 0, dist: Double = 7.0) =
      ReaverAlwaysAttackInRange.applies(isReaver = isReaver, cooldownLeft = cooldown, scarabs = scarabs,
        shieldWound = wound, nearestEnemyTiles = dist)
    assert(applies())
    // Band edges are strict: healthy 7.9, wounded 7.5.
    assert(applies(dist = 7.89))
    assert( ! applies(dist = 7.9))
    assert(applies(wound = 31, dist = 7.49))
    assert( ! applies(wound = 31, dist = 7.5))
    assert( ! applies(wound = 31, dist = 7.9))
    // Unloaded or cooling hulls never claim the leg.
    assert( ! applies(cooldown = 1))
    assert( ! applies(scarabs = 0))
    assert( ! applies(isReaver = false))
  }
}
