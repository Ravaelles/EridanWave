package Micro.Actions.Commands

import org.scalatest.funsuite.AnyFunSuite

class AttackActionSuite extends AnyFunSuite {

  test("a healthy loaded dragoon plants instead of chasing past the shot (16Drag_v_16Drag)") {
    // Owner order: Move orders never shoot, so marching past a hittable
    // warrior with a loaded gun donates every volley - hold and spend
    // instead. The designated pick stays (focus is never re-pointed);
    // chases, retreats and masonry walks keep today's legs.
    assert(Attack.healthyVolleyHp == 80)
    assert(Attack.plantsInsteadOfChasing(isDragoon = true, totalHealth = 81, cooldownLeft = 0, shouldFight = true, hasLiveDuel = true, hasHittableWarrior = true))
    assert(Attack.plantsInsteadOfChasing(isDragoon = true, totalHealth = 180, cooldownLeft = 0, shouldFight = true, hasLiveDuel = true, hasHittableWarrior = true))
    assert( ! Attack.plantsInsteadOfChasing(isDragoon = true, totalHealth = 80, cooldownLeft = 0, shouldFight = true, hasLiveDuel = true, hasHittableWarrior = true))
    assert( ! Attack.plantsInsteadOfChasing(isDragoon = true, totalHealth = 81, cooldownLeft = 1, shouldFight = true, hasLiveDuel = true, hasHittableWarrior = true))
    assert( ! Attack.plantsInsteadOfChasing(isDragoon = true, totalHealth = 81, cooldownLeft = 0, shouldFight = false, hasLiveDuel = true, hasHittableWarrior = true))
    assert( ! Attack.plantsInsteadOfChasing(isDragoon = true, totalHealth = 81, cooldownLeft = 0, shouldFight = true, hasLiveDuel = false, hasHittableWarrior = true))
    assert( ! Attack.plantsInsteadOfChasing(isDragoon = true, totalHealth = 81, cooldownLeft = 0, shouldFight = true, hasLiveDuel = true, hasHittableWarrior = false))
    assert( ! Attack.plantsInsteadOfChasing(isDragoon = false, totalHealth = 180, cooldownLeft = 0, shouldFight = true, hasLiveDuel = true, hasHittableWarrior = true))
  }
}
