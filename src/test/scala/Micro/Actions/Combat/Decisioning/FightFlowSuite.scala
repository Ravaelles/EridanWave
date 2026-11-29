package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite

/**
 * FightFlow kernel: the phase priority, pinned field by field. Each
 * test holds every other field fixed and flips one edge - a reorder
 * fails here first, never in a game. Retreat reads the squad verdict
 * (held bus, overrules, latches), never a lone wound: the builder
 * maps it from RetreatVerdict.heldArmy, and these rows pin that a
 * wounded hull without squad orders does not retreat here.
 */
class FightFlowSuite extends AnyFunSuite {

  private val base = FightSnapshot(
    canAct = true,
    dodgeNeeded = false,
    marchOwnsFeet = false,
    crucialVictimArmed = false,
    retreatOrdered = false,
    loadedShot = false,
    kiteWanted = false,
    dressHolds = false,
    closeCalled = false,
    searchWanted = false)

  test("no orders, no duel: the feet belong to no fight") {
    assert(FightFlow.phaseFor(base.copy(canAct = false)) == FightPhase.March)
    assert(FightFlow.phaseFor(base.copy(canAct = false, dodgeNeeded = true)) == FightPhase.March)
  }

  test("dodge outranks everything, even a loaded gun") {
    assert(FightFlow.phaseFor(base.copy(dodgeNeeded = true)) == FightPhase.Dodge)
    assert(FightFlow.phaseFor(base.copy(dodgeNeeded = true, loadedShot = true, retreatOrdered = true)) == FightPhase.Dodge)
  }

  test("march-owned feet skip the duel, but never the dodge") {
    assert(FightFlow.phaseFor(base.copy(marchOwnsFeet = true)) == FightPhase.March)
    assert(FightFlow.phaseFor(base.copy(marchOwnsFeet = true, crucialVictimArmed = true, loadedShot = true, closeCalled = true)) == FightPhase.March)
    assert(FightFlow.phaseFor(base.copy(marchOwnsFeet = true, dodgeNeeded = true)) == FightPhase.Dodge)
  }

  test("crucial victims die even while leaving") {
    assert(FightFlow.phaseFor(base.copy(crucialVictimArmed = true)) == FightPhase.CrucialShoot)
    assert(FightFlow.phaseFor(base.copy(crucialVictimArmed = true, retreatOrdered = true, loadedShot = true)) == FightPhase.CrucialShoot)
  }

  test("retreat outranks the volley: a leaving hull walks") {
    assert(FightFlow.phaseFor(base.copy(retreatOrdered = true)) == FightPhase.Retreat)
    assert(FightFlow.phaseFor(base.copy(retreatOrdered = true, loadedShot = true)) == FightPhase.Retreat)
    assert(FightFlow.phaseFor(base.copy(retreatOrdered = true, kiteWanted = true, dressHolds = true)) == FightPhase.Retreat)
  }

  test("a wound without squad orders never retreats here") {
    assert(FightFlow.phaseFor(base.copy(kiteWanted = true)) == FightPhase.Kite)
    assert(FightFlow.phaseFor(base.copy(loadedShot = true)) == FightPhase.Shoot)
  }

  test("a loaded gun never yields ground") {
    assert(FightFlow.phaseFor(base.copy(loadedShot = true, kiteWanted = true)) == FightPhase.Shoot)
    assert(FightFlow.phaseFor(base.copy(loadedShot = true, kiteWanted = true, dressHolds = true)) == FightPhase.Shoot)
  }

  test("a cooling pressed hull yields instead of closing, but hunts ghosts first") {
    assert(FightFlow.phaseFor(base.copy(kiteWanted = true, dressHolds = true)) == FightPhase.Kite)
    assert(FightFlow.phaseFor(base.copy(kiteWanted = true, dressHolds = true, closeCalled = true)) == FightPhase.Kite)
    assert(FightFlow.phaseFor(base.copy(searchWanted = true, kiteWanted = true, dressHolds = true, closeCalled = true)) == FightPhase.Search)
  }

  test("an unpressed line holds before it closes") {
    assert(FightFlow.phaseFor(base.copy(dressHolds = true)) == FightPhase.Dress)
    assert(FightFlow.phaseFor(base.copy(dressHolds = true, closeCalled = true)) == FightPhase.Dress)
  }

  test("a broken line closes, ghosts divert to the hunt, then marches") {
    assert(FightFlow.phaseFor(base.copy(closeCalled = true)) == FightPhase.Close)
    assert(FightFlow.phaseFor(base.copy(closeCalled = true, searchWanted = true)) == FightPhase.Search)
    assert(FightFlow.phaseFor(base.copy(searchWanted = true)) == FightPhase.Search)
    assert(FightFlow.phaseFor(base) == FightPhase.March)
  }
}
