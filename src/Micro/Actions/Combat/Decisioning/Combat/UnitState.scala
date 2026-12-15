package Micro.Actions.Combat.Decisioning.Combat

/**
 * Unit state (owner order, unit-state dispatch): one state per unit per
 * frame, decided once in this pure kernel from the same snapshot the
 * phase kernel reads. The state names who owns the frame - the
 * dispatcher only walks that family's phases, never the whole table:
 * a fighting hull never marches, a kiting hull never dresses, an
 * advancing hull never duels. Field order is the contract, mirroring
 * FightPhaseKernel row for row - a reorder fails in the suite, never
 * in a game. Retreat reads the squad verdict (held bus, overrules,
 * latches) exactly like the phase kernel; the family below is the only
 * exclusivity the dispatcher enforces.
 */
sealed trait UnitState { def key: String }

object UnitState {

  /** Leaving: dodge and retreat. Guns stay silent. */
  case object Fleeing extends UnitState { val key: String = "Fleeing" }

  /** Killing what is in reach: the volley plus the duel close. */
  case object Fighting extends UnitState { val key: String = "Fighting" }

  /** Yielding while cooling: the kite alone, loaded volleys plant. */
  case object Kiting extends UnitState { val key: String = "Kiting" }

  /** Closing to kill: the duel close. */
  case object Closing extends UnitState { val key: String = "Closing" }

  /** Feet own the frame: dressing, leashing, rejoining, marching. */
  case object Advancing extends UnitState { val key: String = "Advancing" }

  /** En route to the pack: only survival, retreat, a loaded shot and
    * the march walk - no dress, no kite, no duel close while travelling. */
  case object Joining extends UnitState { val key: String = "Joining" }

  /** No orders, no duel: the feet belong to no fight, walk only. */
  case object Idle extends UnitState { val key: String = "Idle" }

  def stateFor(s: FightSnapshot): UnitState =
    if ( ! s.canAct) Idle
    else if (s.dodgeNeeded) Fleeing
    // En route (owner order): retreat and a loaded shot preempt the
    // walk, everything else yields - a fresh hull travelling to a
    // forming pack never dresses, kites or closes beside it. Only
    // joining=true reads this row; the old order below is untouched.
    else if (s.joining && s.retreatOrdered) Fleeing
    else if (s.joining && s.loadedShot) Fighting
    else if (s.joining) Joining
    else if (s.marchOwnsFeet) Advancing
    else if (s.retreatOrdered) Fleeing
    else if (s.loadedShot) Fighting
    else if (s.kiteWanted && ! s.drillStandsDown) Kiting
    else if (s.forcedDuel) Closing
    else if (s.dressHolds) Advancing
    else if (s.closeCalled) Closing
    else Advancing

  /**
   * The only phases the state may walk, below the pre-gates the
   * dispatcher always runs first (Dodge and Retreat own survival
   * whatever the state says). Disjoint by construction outside the
   * pre-gates: Shoot and Close belong to Fighting, Kite to Kiting,
   * Close to Closing, Dress and March to Advancing, March alone to
   * Idle. F7: the dead CrucialShoot and Search phases are gone from
   * every family - the table never walked them.
   */
  def family(state: UnitState): Set[FightPhase] = state match {
    case Fleeing   => Set(FightPhase.Dodge, FightPhase.Retreat)
    case Fighting  => Set(FightPhase.Shoot, FightPhase.Close)
    case Kiting    => Set(FightPhase.Kite)
    case Closing   => Set(FightPhase.Close)
    case Advancing => Set(FightPhase.Dress, FightPhase.March)
    case Joining   => Set(FightPhase.March)
    case Idle      => Set(FightPhase.March)
  }

  /**
   * March backstop (owner order, unit-state follow-up N1): a Closing
   * frame with no claim and no foe in the contact band strands the hull
   * - the duel has no local business (vetoed, declined or windowless),
   * so the march roams instead of standing. Contact frames never
   * backstop: the duel owns them even abstaining (explicit hold).
   * Kiting never backstops: the kite owns yielding absolutely.
   */
  def backstopMarch(state: UnitState, claimed: Boolean, foeNearContact: Boolean): Boolean =
    ! claimed && ! foeNearContact && state == Closing

  /**
   * The state owning a claimed phase: the shadow input. Survival
   * never maps (the dispatcher preempts before any state is read).
   */
  def stateOfPhase(phase: FightPhase): UnitState = phase match {
    case FightPhase.Dodge        => throw new IllegalArgumentException("survival preempts states")
    case FightPhase.Retreat      => Fleeing
    case FightPhase.Shoot        => Fighting
    case FightPhase.Kite         => Kiting
    case FightPhase.Dress        => Advancing
    case FightPhase.Close        => Closing
    case FightPhase.Joining      => Joining
    case FightPhase.March        => Advancing
  }
}
