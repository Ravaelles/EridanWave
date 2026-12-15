package Micro.Actions.Combat.Decisioning.Combat

/**
 * One order per duel frame (owner order: Kite / Fight / Engage / Move /
 * Retreat): every duel behavior groups under exactly one order, and the
 * order owns the execution form - the legs never decide. The mapping
 * below pins today's phase table into the vocabulary; the per-order
 * verdicts migrate here one at a time (Kite and Retreat already own
 * theirs: KiteDecision, RetreatVerdict). Dodge never maps: survival
 * preempts before any order is read.
 */
sealed trait DuelOrder {
  def key: String
}

object DuelOrder {

  /** Yielding while cooling; a loaded volley still spends first. */
  case object Kite extends DuelOrder { val key: String = "Kite" }

  /** Killing what is in reach: volleys, stands, brawls, always-attacks. */
  case object Fight extends DuelOrder { val key: String = "Fight" }

  /** Closing to kill: pushes, hunts, scavenges, the duel itself. */
  case object Engage extends DuelOrder { val key: String = "Engage" }

  /** Feet own the frame: marching, dressing, leashing, rejoining. */
  case object Move extends DuelOrder { val key: String = "Move" }

  /** Leaving: with gun, covered, or walking home. */
  case object Retreat extends DuelOrder { val key: String = "Retreat" }

  /**
   * Phase vocabulary, pinned: the shipped table's grouping in the five
   * orders. Dress reads Move - the feet own the frame while the gun
   * only positions (revisit if Abuse earns its own order). F7: the dead
   * CrucialShoot (Fight) and Search (Engage) rows are gone with their
   * phases - the table never walked them.
   */
  def fromPhase(phase: FightPhase): DuelOrder =
    phase match {
      case FightPhase.Retreat                => Retreat
      case FightPhase.Shoot                  => Fight
      case FightPhase.Kite                   => Kite
      case FightPhase.Dress                  => Move
      case FightPhase.Close                  => Engage
      case FightPhase.Joining                => Move
      case FightPhase.March                  => Move
      case FightPhase.Dodge                  => throw new IllegalArgumentException("survival preempts orders")
    }
}
