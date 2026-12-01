package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.Shared.GuardBreak

/**
 * Stale-guard break (owner order, Dragoons_v_Zealots): an unclaimed
 * warrior still holding its spawn PlayerGuard order never fights, so
 * the frame ends with a stale order and no volley. The break sends it
 * at the nearest hittable foe instead of standing. Cover, never
 * doctrine - the duel dispatch owns every claimed frame; this only
 * fires where nothing claimed, and the GuardBreak act keeps the stall
 * counted while the deeper unclaimed-frame hole is diagnosed.
 */
class GuardBreakSuite extends AnyFunSuite {

  test("a standing guard with something hittable breaks to attack") {
    assert(GuardBreak.shouldBreak(isWarrior = true, loaded = false, hasGuardOrder = true, retreating = false, hasHittable = true))
  }

  test("workers, cargo and retreats never break the guard") {
    assert( ! GuardBreak.shouldBreak(isWarrior = false, loaded = false, hasGuardOrder = true, retreating = false, hasHittable = true))
    assert( ! GuardBreak.shouldBreak(isWarrior = true, loaded = true, hasGuardOrder = true, retreating = false, hasHittable = true))
    assert( ! GuardBreak.shouldBreak(isWarrior = true, loaded = false, hasGuardOrder = true, retreating = true, hasHittable = true))
  }

  test("no guard order or nothing hittable means no break") {
    assert( ! GuardBreak.shouldBreak(isWarrior = true, loaded = false, hasGuardOrder = false, retreating = false, hasHittable = true))
    assert( ! GuardBreak.shouldBreak(isWarrior = true, loaded = false, hasGuardOrder = true, retreating = false, hasHittable = false))
  }
}
