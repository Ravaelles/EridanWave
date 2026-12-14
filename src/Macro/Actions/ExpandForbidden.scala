package Macro.Actions

/**
 * Second-base veto (no game access): one home for "would we cancel a
 * morphing Nexus right after ordering it". Ordering and cancelling
 * read the same predicate, so a base the veto forbids never gets
 * ordered in the first place - the order/cancel saw that donated
 * 100 minerals per cycle is structurally impossible instead of
 * merely unlikely.
 *
 * Weak means weak (owner order): at or below 115 skim the line builds
 * warriors, not bases - expanding behind a handful donates the game,
 * so the veto fires on the army score alone. Past nine minutes the
 * base is unconditional either way: comebacks need gates, and gates
 * need gas. The older ten-minute backbone and twelve-minute clocks
 * below stay as deeper backstops, unreachable past nine.
 *
 * The cancel side reads the Dark Templar clause or the weak line:
 * an unanswered blade with no Forge money kills the morphing base
 * for free, so the refund funds detection instead - and a morphing
 * base behind 115 skim never pays for itself, so that refund builds
 * the army instead.
 */
object ExpandForbidden {

  /** Past this game time the second base is unconditional. */
  val freeMinutes: Double = 9.0

  /** At or below this army value the line builds warriors, not bases. */
  val weakArmyUnits: Double = 115.0

  /** Past this game time with the backbone below, expand freely. */
  val allowMinutes: Double = 10.0

  /** Past this army value with ten minutes, expand freely. */
  val allowArmyUnits: Double = 160.0

  /** Past this game time the second base is unconditional. */
  val forceMinutes: Double = 12.0

  /**
   * Ordering veto (pure numbers for the suite): forbid while weak,
   * behind or Dark-Templar-threatened, unless the game clock or the
   * backbone already earned the base. Weak means weak, full stop
   * (owner order): at or below 115 skim the line builds warriors,
   * not bases - expanding behind a handful donates the game.
   * Past nine minutes the base is unconditional either way.
   */
  def check(
    minutes: Double,
    armyStrengthUnits: Double,
    enemyStronger: Boolean,
    darkTemplarShown: Boolean,
    detectionReady: Boolean,
    forgeAffordable: Boolean): Boolean = {
    if (minutes >= freeMinutes) false
    else if (armyStrengthUnits <= weakArmyUnits) true
    else if (minutes >= allowMinutes && armyStrengthUnits >= allowArmyUnits) false
    else enemyStronger || (darkTemplarShown && ! detectionReady && ! forgeAffordable)
  }

  /**
   * Cancel veto (pure numbers for the suite): an in-flight morphing
   * Nexus dies to an unanswered blade with no Forge money - the
   * imminent-doom refund funds detection instead. Or the line is weak
   * (owner order): a morphing base behind 115 skim never pays for
   * itself, so the refund builds the army instead. Past nine minutes
   * neither fires.
   */
  def shouldCancelBase(
    minutes: Double,
    morphing: Boolean,
    darkTemplarShown: Boolean,
    detectionReady: Boolean,
    forgeAffordable: Boolean,
    armyStrengthUnits: Double): Boolean =
    morphing &&
      minutes < freeMinutes &&
      ((darkTemplarShown && ! detectionReady && ! forgeAffordable) ||
        armyStrengthUnits <= weakArmyUnits)
}
