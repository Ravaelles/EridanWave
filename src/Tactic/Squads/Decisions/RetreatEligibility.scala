package Tactic.Squads.Decisions

/**
 * Retreat eligibility (owner order): initiation rights live at
 * the front of the squad. Only the forty percent of hulls
 * nearest the enemy may start a retreat - and when one does,
 * the stored posture escalates the whole squad (SquadAttack).
 * The rear sixty percent never walks home on its own verdict:
 * past formation range it dresses with the line instead.
 * One decider for who may retreat; the posture stays the one
 * verdict for whether the squad retreats.
 */
object RetreatEligibility {

  /** Front share, as a fraction of the squad (owner order). */
  val frontShare: Double = 0.4

  /** Front band (pure ranks for the suite): rank zero stands
    * nearest the enemy. A lone hull is always the front. */
  def isFront(rankIndex: Int, squadSize: Int): Boolean =
    squadSize <= 1 || rankIndex < Math.ceil(frontShare * squadSize).toInt

  /** May this hull start a retreat (pure ranks for the suite). */
  def mayRetreat(rankIndex: Int, squadSize: Int): Boolean =
    isFront(rankIndex, squadSize)

  /** Rear dress (pure tiles for the suite): outside the band and
    * past formation range from the nearest foe, the hull dresses
    * with the line instead of walking home past it. */
  def shouldDress(eligible: Boolean, distToEnemyTiles: Double, dressRangeTiles: Double): Boolean =
    ! eligible && distToEnemyTiles > dressRangeTiles
}
