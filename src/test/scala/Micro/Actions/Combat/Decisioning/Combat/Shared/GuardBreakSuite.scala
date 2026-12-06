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

  test("a designated victim just out of reach earns the attack, never a stand (4+3Zeal)") {
    // Owner order: an unclaimed hull with a designated pick inside the
    // contact band walks it down instead of posing - the duel abstained
    // and the march never picked it up, but the pick sits two tiles out.
    // In reach needs no order (auto-attack owns it); wounded hulls keep
    // the forced window's floor; the drill still owns forming frames.
    assert(GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = true, mayFight = true, drilling = false, retreating = false, totalHp = 100, designatedBeyondTiles = 0.6))
    assert(GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = true, mayFight = true, drilling = false, retreating = false, totalHp = 40, designatedBeyondTiles = 2.0))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = true, mayFight = true, drilling = false, retreating = false, totalHp = 100, designatedBeyondTiles = 0.0))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = true, mayFight = true, drilling = false, retreating = false, totalHp = 100, designatedBeyondTiles = 2.1))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = true, mayFight = true, drilling = false, retreating = false, totalHp = 39, designatedBeyondTiles = 0.6))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = true, mayFight = true, drilling = false, retreating = true, totalHp = 100, designatedBeyondTiles = 0.6))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = false, mayFight = true, drilling = false, retreating = false, totalHp = 100, designatedBeyondTiles = 0.6))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = true, mayFight = false, drilling = false, retreating = false, totalHp = 100, designatedBeyondTiles = 0.6))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = true, canMove = true, advance = true, mayFight = true, drilling = true, retreating = false, totalHp = 100, designatedBeyondTiles = 0.6))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = true, canMove = false, advance = true, mayFight = true, drilling = false, retreating = false, totalHp = 100, designatedBeyondTiles = 0.6))
    assert( ! GuardBreak.shouldForceDesignated(isWarrior = false, canMove = true, advance = true, mayFight = true, drilling = false, retreating = false, totalHp = 100, designatedBeyondTiles = 0.6))
  }
}
