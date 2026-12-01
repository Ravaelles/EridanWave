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
 * only ranks them. The hint below tells a predicted order where its
 * table walk starts; the pre-gates always run first whatever it says.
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

  /**
   * First table phase for an order hint (suite-pinned): below the
   * pre-gates the walk starts where the kernel points - Fight loses
   * nothing (Shoot is fourth), Engage skips Shoot, Kite skips Shoot
   * and Search, Move skips down to Dress. Retreat and the gap hint
   * start right below the pre-gates.
   */
  private[Decisioning] def hintStart(hint: Option[DuelOrder]): FightPhase = hint match {
    case Some(DuelOrder.Engage) => FightPhase.Search
    case Some(DuelOrder.Kite)   => FightPhase.Kite
    case Some(DuelOrder.Move)   => FightPhase.Dress
    case _                      => FightPhase.Shoot
  }
}
