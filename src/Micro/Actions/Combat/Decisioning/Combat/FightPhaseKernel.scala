package Micro.Actions.Combat.Decisioning.Combat

/**
 * Fight-phase kernel (owner order, FightFlow): pure priority over the
 * snapshot, nothing else. Field order is the contract - Dodge beats
 * march-owned feet, feet beat CrucialShoot, CrucialShoot beats Retreat,
 * Retreat beats Shoot, Shoot beats Search, Search beats Kite, Kite
 * beats Dress, Dress beats Close, Close beats March. Retreat reads the
 * squad verdict (held bus, overrules, latches) - a wounded hull without
 * squad orders never retreats here. Presses (ling, mirror, early,
 * hydra, terran) arrive inside kiteWanted from the verdict; the kernel
 * only ranks them. Below the pre-gates the walk covers the unit
 * state's family outright (UnitState.family) - no hint, no fallback
 * into alien phases, so there is nothing to predict here.
 */
object FightPhaseKernel {

  def phaseFor(s: FightSnapshot): FightPhase =
    if ( ! s.canAct) FightPhase.March // No orders, no duel: the feet belong to no fight.
    else if (s.dodgeNeeded) FightPhase.Dodge
    else if (s.marchOwnsFeet) FightPhase.March
    else if (s.crucialVictimArmed) FightPhase.CrucialShoot
    else if (s.retreatOrdered) FightPhase.Retreat
    else if (s.loadedShot) FightPhase.Shoot
    else if (s.searchWanted) FightPhase.Search
    else if (s.kiteWanted) FightPhase.Kite
    else if (s.dressHolds) FightPhase.Dress
    else if (s.closeCalled) FightPhase.Close
    else FightPhase.March
}
