package Micro.Actions.Combat.Decisioning.Combat

import org.scalatest.funsuite.AnyFunSuite

/**
 * UnitState: one state per unit per frame, decided once in a pure
 * kernel. The state names who owns the frame - the dispatcher only
 * walks that family's phases. Each row pins the same priority the
 * phase kernel pins: dodge beats march-owned feet, feet beat retreat,
 * retreat beats the volley, the volley beats the kite, the kite beats
 * the dress, the dress beats the close, the close beats the march.
 * F7: the dead CrucialShoot/Search rows are gone - neither phase had
 * a group in the live table.
 */
class UnitStateSuite extends AnyFunSuite {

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

  test("no orders, no duel: the hull is idle and walks only") {
    assert(UnitState.stateFor(base.copy(canAct = false)) == UnitState.Idle)
    assert(UnitState.family(UnitState.Idle) == Set(FightPhase.March))
  }

  test("dodge and retreat are fleeing") {
    assert(UnitState.stateFor(base.copy(dodgeNeeded = true)) == UnitState.Fleeing)
    assert(UnitState.stateFor(base.copy(retreatOrdered = true)) == UnitState.Fleeing)
    assert(UnitState.stateFor(base.copy(loadedShot = true)) == UnitState.Fighting)
  }

  test("march-owned feet are advancing, never fighting") {
    assert(UnitState.stateFor(base.copy(marchOwnsFeet = true)) == UnitState.Advancing)
    assert(UnitState.stateFor(base.copy(marchOwnsFeet = true, loadedShot = true, kiteWanted = true)) == UnitState.Advancing)
  }

  test("a loaded gun is fighting: shoot plus the duel close, no march, no dress") {
    assert(UnitState.stateFor(base.copy(loadedShot = true)) == UnitState.Fighting)
    assert(UnitState.family(UnitState.Fighting) == Set(FightPhase.Shoot, FightPhase.Close))
  }

  test("a pressed cooling hull is kiting, and kite walks alone") {
    assert(UnitState.stateFor(base.copy(kiteWanted = true)) == UnitState.Kiting)
    assert(UnitState.stateFor(base.copy(kiteWanted = true, dressHolds = true, closeCalled = true)) == UnitState.Kiting)
    assert(UnitState.family(UnitState.Kiting) == Set(FightPhase.Kite))
  }

  test("a broken line is closing: the duel close, never march") {
    assert(UnitState.stateFor(base.copy(closeCalled = true)) == UnitState.Closing)
    assert(UnitState.family(UnitState.Closing) == Set(FightPhase.Close))
  }

  test("a dressed line and the open field are advancing") {
    assert(UnitState.stateFor(base.copy(dressHolds = true)) == UnitState.Advancing)
    assert(UnitState.stateFor(base) == UnitState.Advancing)
    assert(UnitState.family(UnitState.Advancing) == Set(FightPhase.Dress, FightPhase.March))
  }

  test("fleeing owns survival only: dodge and retreat") {
    assert(UnitState.family(UnitState.Fleeing) == Set(FightPhase.Dodge, FightPhase.Retreat))
  }

  test("every non-survival phase belongs to exactly one state") {
    val all = Vector(
      FightPhase.Retreat,
      FightPhase.Shoot, FightPhase.Kite,
      FightPhase.Dress, FightPhase.Close, FightPhase.March)
    assert(all.map(UnitState.stateOfPhase).toSet.size == 5)
    assert(all.forall(p => UnitState.family(UnitState.stateOfPhase(p)).contains(p)))
  }

  test("a forced window closes instead of dressing: the fight owns the approach") {
    assert(UnitState.stateFor(base.copy(forcedDuel = true)) == UnitState.Closing)
    assert(UnitState.stateFor(base.copy(forcedDuel = true, dressHolds = true)) == UnitState.Closing)
    assert(UnitState.stateFor(base.copy(forcedDuel = true, kiteWanted = true)) == UnitState.Kiting)
    assert(UnitState.stateFor(base.copy(forcedDuel = true, loadedShot = true)) == UnitState.Fighting)
  }

  test("a forced drill stands the kite down: the window closes instead") {
    assert(UnitState.stateFor(base.copy(kiteWanted = true, drillStandsDown = true)) == UnitState.Advancing)
    assert(UnitState.stateFor(base.copy(kiteWanted = true, drillStandsDown = true, forcedDuel = true)) == UnitState.Closing)
    assert(UnitState.stateFor(base.copy(kiteWanted = true, drillStandsDown = false)) == UnitState.Kiting)
  }

  test("the state agrees with the phase kernel on every row but the forced window") {
    val rows = Vector(
      base.copy(canAct = false),
      base.copy(dodgeNeeded = true),
      base.copy(marchOwnsFeet = true),
      base.copy(retreatOrdered = true),
      base.copy(loadedShot = true),
      base.copy(kiteWanted = true),
      base.copy(dressHolds = true),
      base.copy(closeCalled = true),
      base)
    rows.foreach(s => assert(
      UnitState.family(UnitState.stateFor(s)).contains(FightPhaseKernel.phaseFor(s)),
      s"state ${UnitState.stateFor(s)} must walk phase ${FightPhaseKernel.phaseFor(s)}"))
  }

  test("an en-route hull only walks: family March, Joining state") {
    // Owner order (Reinforcement): joining preempts the duel but never
    // survival or the spent volley - retreat still flees, a loaded shot
    // still fights, everything else yields to the walk.
    assert(UnitState.stateFor(base.copy(joining = true, retreatOrdered = true)) == UnitState.Fleeing)
    assert(UnitState.stateFor(base.copy(joining = true, loadedShot = true)) == UnitState.Fighting)
    assert(UnitState.stateFor(base.copy(joining = true)) == UnitState.Joining)
    assert(UnitState.stateFor(base.copy(joining = true, kiteWanted = true, dressHolds = true, closeCalled = true)) == UnitState.Joining)
    assert(UnitState.family(UnitState.Joining) == Set(FightPhase.March))
  }

  test("the two vocabularies agree: every order reads its state") {
    // Owner order (unit-state dispatch): DuelOrder names the frame for
    // the trace, UnitState names its owner for the walk - the table
    // below pins both readings of every non-survival phase, so neither
    // vocabulary drifts silently. Dodge never maps: survival preempts
    // before any order or state is read.
    val pairs = Vector(
      (FightPhase.Retreat, DuelOrder.Retreat, UnitState.Fleeing),
      (FightPhase.Shoot, DuelOrder.Fight, UnitState.Fighting),
      (FightPhase.Kite, DuelOrder.Kite, UnitState.Kiting),
      (FightPhase.Dress, DuelOrder.Move, UnitState.Advancing),
      (FightPhase.Close, DuelOrder.Engage, UnitState.Closing),
      (FightPhase.Joining, DuelOrder.Move, UnitState.Joining),
      (FightPhase.March, DuelOrder.Move, UnitState.Advancing))
    pairs.foreach { case (phase, order, state) =>
      assert(DuelOrder.fromPhase(phase) == order, s"$phase must read $order")
      assert(UnitState.stateOfPhase(phase) == state, s"$phase must read $state")
    }
  }
}
