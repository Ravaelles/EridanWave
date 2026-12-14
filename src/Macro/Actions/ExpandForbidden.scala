package Macro.Actions

/**
 * Second-base veto (no game access): one home for "would we cancel a
 * morphing Nexus right after ordering it". Ordering and cancelling
 * read the same predicate, so a base the veto forbids never gets
 * ordered in the first place - the order/cancel saw that donated
 * 100 minerals per cycle is structurally impossible instead of
 * merely unlikely.
 *
 * Safety margin (owner order): the army expands only from a clear
 * advantage - at or below 115 on the global score (100 is parity)
 * the line builds warriors, not bases, since expanding behind a
 * handful donates the game. Past nine minutes the base is
 * unconditional either way: comebacks need gates, and gates need gas.
 *
 * The cancel side reads the Dark Templar clause or the margin: an
 * unanswered blade with no Forge money kills the morphing base for
 * free, so the refund funds detection instead - and a morphing base
 * without a commanding +15% never pays for itself, so that refund
 * builds the army instead.
 */
object ExpandForbidden {

  /** Past this game time the second base is unconditional. */
  val freeMinutes: Double = 9.0

  /** At or above this global score the line may expand. */
  val advantageBar: Double = 115.0

  /**
   * Reactive-expansion veto (pure numbers for the suite, owner order):
   * a reactive second base needs a commanding +15% global score before
   * nine minutes - planned openers never read this gate, so fast
   * expands stay exactly as designed and only mid-game greed gets
   * held to the army it can defend.
   */
  def forbidWeakReactive(minutes: Double, advantageScore: Double): Boolean =
    minutes < freeMinutes && advantageScore <= advantageBar

  /**
   * Ordering veto (pure numbers for the suite): forbid without a
   * commanding +15%, behind, or Dark-Templar-threatened. Past nine
   * minutes the base is unconditional either way.
   */
  def check(
    minutes: Double,
    advantageScore: Double,
    enemyStronger: Boolean,
    darkTemplarShown: Boolean,
    detectionReady: Boolean,
    forgeAffordable: Boolean): Boolean = {
    if (minutes >= freeMinutes) false
    else if (advantageScore <= advantageBar) true
    else enemyStronger || (darkTemplarShown && ! detectionReady && ! forgeAffordable)
  }

  /**
   * Cancel veto (pure numbers for the suite): an in-flight morphing
   * Nexus dies to an unanswered blade with no Forge money - the
   * imminent-doom refund funds detection instead. Or the line has no
   * commanding +15%: a morphing base without it never pays for
   * itself, so the refund builds the army instead. Past nine minutes
   * neither fires.
   */
  def shouldCancelBase(
    minutes: Double,
    morphing: Boolean,
    darkTemplarShown: Boolean,
    detectionReady: Boolean,
    forgeAffordable: Boolean,
    advantageScore: Double): Boolean =
    morphing &&
      minutes < freeMinutes &&
      ((darkTemplarShown && ! detectionReady && ! forgeAffordable) ||
        advantageScore <= advantageBar)
}
