package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.{FightPhase, FightPhaseKernel, FightSnapshot}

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
    retreatOrdered = false,
    loadedShot = false,
    kiteWanted = false,
    dressHolds = false,
    closeCalled = false,
    forcedDuel = false,
    drillStandsDown = false)

  test("no orders, no duel: the feet belong to no fight") {
    assert(FightPhaseKernel.phaseFor(base.copy(canAct = false)) == FightPhase.March)
    assert(FightPhaseKernel.phaseFor(base.copy(canAct = false, dodgeNeeded = true)) == FightPhase.March)
  }

  test("dodge outranks everything, even a loaded gun") {
    assert(FightPhaseKernel.phaseFor(base.copy(dodgeNeeded = true)) == FightPhase.Dodge)
    assert(FightPhaseKernel.phaseFor(base.copy(dodgeNeeded = true, loadedShot = true, retreatOrdered = true)) == FightPhase.Dodge)
  }

  test("march-owned feet skip the duel, but never the dodge") {
    assert(FightPhaseKernel.phaseFor(base.copy(marchOwnsFeet = true)) == FightPhase.March)
    assert(FightPhaseKernel.phaseFor(base.copy(marchOwnsFeet = true, loadedShot = true, closeCalled = true)) == FightPhase.March)
    assert(FightPhaseKernel.phaseFor(base.copy(marchOwnsFeet = true, dodgeNeeded = true)) == FightPhase.Dodge)
  }

  test("retreat outranks the volley: a leaving hull walks") {
    assert(FightPhaseKernel.phaseFor(base.copy(retreatOrdered = true)) == FightPhase.Retreat)
    assert(FightPhaseKernel.phaseFor(base.copy(retreatOrdered = true, loadedShot = true)) == FightPhase.Retreat)
    assert(FightPhaseKernel.phaseFor(base.copy(retreatOrdered = true, kiteWanted = true, dressHolds = true)) == FightPhase.Retreat)
  }

  test("an en-route hull walks: retreat and a loaded shot preempt, everything else yields") {
    // Owner order (Reinforcement): joining preempts the duel but never
    // survival or the spent volley - the same exceptions UnitState reads.
    assert(FightPhaseKernel.phaseFor(base.copy(joining = true, retreatOrdered = true)) == FightPhase.Retreat)
    assert(FightPhaseKernel.phaseFor(base.copy(joining = true, loadedShot = true)) == FightPhase.Shoot)
    assert(FightPhaseKernel.phaseFor(base.copy(joining = true)) == FightPhase.Joining)
    assert(FightPhaseKernel.phaseFor(base.copy(joining = true, kiteWanted = true, dressHolds = true, closeCalled = true)) == FightPhase.Joining)
    assert(FightPhaseKernel.phaseFor(base.copy(joining = true, dodgeNeeded = true)) == FightPhase.Dodge)
  }

  test("a wound without squad orders never retreats here") {
    assert(FightPhaseKernel.phaseFor(base.copy(kiteWanted = true)) == FightPhase.Kite)
    assert(FightPhaseKernel.phaseFor(base.copy(loadedShot = true)) == FightPhase.Shoot)
  }

  test("a loaded gun never yields ground") {
    assert(FightPhaseKernel.phaseFor(base.copy(loadedShot = true, kiteWanted = true)) == FightPhase.Shoot)
    assert(FightPhaseKernel.phaseFor(base.copy(loadedShot = true, kiteWanted = true, dressHolds = true)) == FightPhase.Shoot)
  }

  test("a cooling pressed hull yields instead of closing") {
    assert(FightPhaseKernel.phaseFor(base.copy(kiteWanted = true, dressHolds = true)) == FightPhase.Kite)
    assert(FightPhaseKernel.phaseFor(base.copy(kiteWanted = true, dressHolds = true, closeCalled = true)) == FightPhase.Kite)
  }

  test("an unpressed line holds before it closes") {
    assert(FightPhaseKernel.phaseFor(base.copy(dressHolds = true)) == FightPhase.Dress)
    assert(FightPhaseKernel.phaseFor(base.copy(dressHolds = true, closeCalled = true)) == FightPhase.Dress)
  }

  test("a broken line closes, then marches") {
    assert(FightPhaseKernel.phaseFor(base.copy(closeCalled = true)) == FightPhase.Close)
    assert(FightPhaseKernel.phaseFor(base) == FightPhase.March)
  }
}
