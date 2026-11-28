package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class DragoonKiteAwaySuite extends AnyFunSuite {

  test("dragoon tuning defaults are pinned") {
    assert(DragoonKiteAway.contactKiteTiles == 2.0)
    assert(DragoonKiteAway.contactKiteCooldown == 15)
    assert(DragoonKiteAway.contactKiteHp == 55)
    assert(DragoonKiteAway.hideAwayCooldown == 6)
    assert(DragoonKiteAway.steadyCooldownFrames == 15)
    assert(DragoonKiteAway.steadyHullHp == 80)
    assert(DragoonKiteAway.steadyContactTiles == 2.7)
    assert(DragoonKiteAway.volleyHoldCooldownFrames == 20)
    assert(DragoonKiteAway.volleyHoldHp == 80)
    assert(DragoonKiteAway.zergShieldWound == 8)
  }

  test("fresh, loaded and clear hulls hold their fire instead of kiting") {
    assert(DragoonKiteAway.holdsFire(cooldownLeft = 0, hitPoints = 100, enemyClose = false))
    assert(DragoonKiteAway.holdsFire(cooldownLeft = 15, hitPoints = 80, enemyClose = false))
    assert( ! DragoonKiteAway.holdsFire(cooldownLeft = 16, hitPoints = 80, enemyClose = false))
    assert( ! DragoonKiteAway.holdsFire(cooldownLeft = 0, hitPoints = 79, enemyClose = false))
    assert( ! DragoonKiteAway.holdsFire(cooldownLeft = 0, hitPoints = 80, enemyClose = true))
  }

  test("cooling-but-healthy hulls hold their volleys in range") {
    assert(DragoonKiteAway.holdsVolley(cooldownLeft = 20, totalHealth = 81))
    assert(DragoonKiteAway.holdsVolley(cooldownLeft = 30, totalHealth = 100))
    assert( ! DragoonKiteAway.holdsVolley(cooldownLeft = 19, totalHealth = 100))
    assert( ! DragoonKiteAway.holdsVolley(cooldownLeft = 20, totalHealth = 80))
    assert( ! DragoonKiteAway.holdsVolley(cooldownLeft = 0, totalHealth = 100))
  }

  test("a cooling dragoon with blades on top always yields, loaded or fresh") {
    assert(DragoonKiteAway.mustFleeContact(cooldownLeft = 15, meleeContact = true, totalHealth = 54))
    assert(DragoonKiteAway.mustFleeContact(cooldownLeft = 30, meleeContact = true, totalHealth = 40))
    assert( ! DragoonKiteAway.mustFleeContact(cooldownLeft = 15, meleeContact = true, totalHealth = 55))
    assert( ! DragoonKiteAway.mustFleeContact(cooldownLeft = 15, meleeContact = true, totalHealth = 100))
    assert( ! DragoonKiteAway.mustFleeContact(cooldownLeft = 14, meleeContact = true, totalHealth = 40))
    assert( ! DragoonKiteAway.mustFleeContact(cooldownLeft = 15, meleeContact = false, totalHealth = 40))
  }

  test("a cooling dragoon always hides from templars, cooldown six and up") {
    assert(DragoonKiteAway.mustHideFromTemplar(cooldownLeft = 6, templarNear = true))
    assert(DragoonKiteAway.mustHideFromTemplar(cooldownLeft = 30, templarNear = true))
    assert( ! DragoonKiteAway.mustHideFromTemplar(cooldownLeft = 5, templarNear = true))
    assert( ! DragoonKiteAway.mustHideFromTemplar(cooldownLeft = 30, templarNear = false))
  }
}
