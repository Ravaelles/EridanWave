package Micro.Actions.Protoss.Dragoon

import Information.Battles.{ApplyEarlyGamePressurePenalty, ArmyStrength}

/**
 * Early PvP retreat (pure numbers, no game access): an attacking handful
 * of Dragoons facing enemy Dragoons breaks off to the middle choke while
 * outnumbered instead of trading into a superior mirror. Below five of
 * ours the pack cannot focus down a ready line; at parity or better it
 * fights. The caller feeds global army counts, not the local duel - the
 * point is the match, not the skirmish.
 */
object DragoonPvpRetreat {

  /** Below this many of our Dragoons the mirror is not taken. */
  val maxDragoons: Int = 5

  def shouldRetreat(
    isDragoon: Boolean,
    enemyIsProtoss: Boolean,
    oursDragoons: Int,
    enemyHasDragoons: Boolean,
    usUnits: Double,
    foeUnits: Double,
    umsMode: Boolean = false): Boolean =
    isDragoon &&
      enemyIsProtoss &&
      oursDragoons < maxDragoons &&
      enemyHasDragoons &&
      foeUnits > 0 &&
      ArmyStrength.units(
        ApplyEarlyGamePressurePenalty.adjust(usUnits, usUnits.toInt, enemyIsProtoss, enemyHasDragoons),
        foeUnits) < ArmyStrength.retreatBelowUnitsFor(umsMode)

  /**
   * Slowlot press (pure flags for the suite, owner order, DragZeal):
   * dragoons are faster than enemy zealots, so with slowlots on the
   * field and nothing else that shoots back, the duel presses instead
   * of withdrawing - the speed edge wins the real fight the sim
   * prices as a loss. Only dragoons read it; a single enemy dragoon
   * (or anything else) returns the normal rules. Dying hulls keep
   * today's retreat: a 35hp hull pressing donates itself either way.
   */
  def pressSlowlot(isDragoon: Boolean, totalHp: Int, hasSlowlotFoes: Boolean, hasOtherFoes: Boolean): Boolean =
    isDragoon && totalHp > Tactic.Squads.Decisions.RetreatAllowed.dyingHp && hasSlowlotFoes && ! hasOtherFoes
}
