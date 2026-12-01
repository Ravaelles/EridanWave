package Micro.Actions.Combat.Decisioning.Combat.Shared

/**
 * Stale-guard break (owner order, Dragoons_v_Zealots): an unclaimed
 * warrior still holding its spawn PlayerGuard order never fights, so
 * the frame ends with a stale order and no volley. Break the guard:
 * attack the nearest hittable foe instead of standing. Cover, never
 * doctrine - the duel dispatch owns every claimed frame; this only
 * fires where nothing claimed (tail net), and the GuardBreak act
 * keeps the stall counted while the deeper unclaimed-frame hole is
 * diagnosed. Never retreats, never boards, never touches workers.
 */
object GuardBreak {

  def shouldBreak(
    isWarrior: Boolean,
    loaded: Boolean,
    hasGuardOrder: Boolean,
    retreating: Boolean,
    hasHittable: Boolean): Boolean =
    isWarrior && ! loaded && hasGuardOrder && ! retreating && hasHittable
}
