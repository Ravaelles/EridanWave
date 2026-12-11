package Micro.Actions.Combat.Decisioning.Combat.Kernels

import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._

/**
 * Technique ladder (owner order, pure flags for the suite): the vote
 * matrix that picks the technique from precomputed flags - no game
 * reads, so the table can be argued with in a test. First match wins, in the
 * historical priority order. CombatTechniques feeds it live flags;
 * the ladder owns the priority, never the reads (DIP).
 */
object TechniqueLadder {

  /** Far-duel bar, in tiles (owner order, 15Drag_v_16Drag): a duel
    * needs an attackable enemy inside this - a designated victim
    * across the map is a march, never a duel. */
  val farDuelTiles: Double = 13.0

  def decide(
    canMove: Boolean,
    latchRetreat: Boolean,
    verdictRetreat: Boolean,
    standGroundNow: Boolean,
    tankLeave: Boolean,
    shouldFight: Boolean,
    hasTarget: Boolean,
    safePassage: Boolean,
    targetInRange: Boolean,
    stormHold: Boolean,
    canFlee: Boolean,
    retreatPermitted: Boolean,
    nearAttackableTiles: Double = 0.0): Technique =
    if ( ! canMove)                                     Fight
    // Latched retreat: once falling back, hold Flee until clear of the
    // deepest threat with margin and the army verdict says fight (or the
    // duel is confident enough to turn inside contact).
    else if (latchRetreat)                              Flee
    // Held verdict owns the duel above the fresh skirmish vote.
    else if (verdictRetreat)                            Flee
    // Single tank verdict: LEAVE walks out through Fallback.
    // FIGHT falls through to the normal duel below.
    else if ( ! standGroundNow && tankLeave)            Fallback
    // No far duels (owner order, 15Drag_v_16Drag): a designated victim
    // with nothing attackable near is a march, never a duel - the
    // technique walks the formation instead of dueling the horizon.
    else if (shouldFight && hasTarget && nearAttackableTiles <= farDuelTiles) Fight
    else if (safePassage && targetInRange)              Fight
    // Templar storm stand: a loaded hull walks into cast range instead
    // of retreating out of it. Gated on siege, not race.
    else if (stormHold)                                 Fight
    else if ( ! canFlee)                                Walk
    // Standing ground never retreats: hold the line and let the engage
    // pick the duel up.
    else if (standGroundNow)                            Fight
    // No permission, no retreat: the frame belongs to the march.
    // Dying hulls and known hard counters keep the old Flee.
    else if (retreatPermitted)                          Flee
    else                                                Walk
}
