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
    visibleContact: Boolean = true,
    atRetreatGoal: Boolean = false,
    regroupToMedoid: Boolean = false): Technique =
    if ( ! canMove)                                     Fight
    // Latched retreat: once falling back, hold Flee until clear of the
    // deepest threat with margin and the army verdict says fight (or the
    // duel is confident enough to turn inside contact). No visible
    // enemy inside twenty tiles stands every flee down (owner order):
    // a latch remembering a fog foe never routes a hull alone. Already
    // at the retreat destination (owner order, BetaStar f8722): the
    // flee executes NOTHING - every flee leg stands down together.
    // Regrouping to the medoid (owner order, BetaStar f16561):
    // retreating past eight tiles of the squad center, the hull
    // walks the center (rear hulls forward, front hulls in) -
    // the march owns the feet, the flee never fires backward.
    else if (latchRetreat && visibleContact && ! atRetreatGoal && ! regroupToMedoid) Flee
    // Held verdict owns the duel above the fresh skirmish vote.
    else if (verdictRetreat && visibleContact && ! atRetreatGoal && ! regroupToMedoid) Flee
    // Single tank verdict: LEAVE walks out through Fallback.
    // FIGHT falls through to the normal duel below.
    else if ( ! standGroundNow && tankLeave)            Fallback
    else if (shouldFight && hasTarget)                  Fight
    else if (safePassage && targetInRange)              Fight
    // Templar storm stand: a loaded hull walks into cast range instead
    // of retreating out of it. Gated on siege, not race.
    else if (stormHold)                                 Fight
    else if ( ! canFlee)                                Walk
    // Standing ground never retreats: hold the line and let the engage
    // pick the duel up.
    else if (standGroundNow)                            Fight
    // No permission, no retreat: the frame belongs to the march.
    // Dying hulls and known hard counters keep the old Flee - under
    // visible contact only, like every flee above, and never from
    // the destination itself.
    else if (retreatPermitted && visibleContact && ! atRetreatGoal && ! regroupToMedoid) Flee
    else                                                Walk
}
