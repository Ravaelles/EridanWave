package Tactic.Squads.Decisions

/**
 * Retreat modes (owner order): one mode per withdrawing cluster,
 * computed once per squad tick from the roster. Slow precious
 * hulls aboard (Reaver, High Templar) set the chain's pace:
 * CAUTIOUS waits at each fallback anchor until the slow hulls
 * arrive - the wait is the pace cap, since move orders always
 * walk full speed - FAST runs the full chain home at once.
 * Per-unit exemptions (reaver out of recall, templar escort)
 * are inputs to this verdict, never beside it.
 */
object RetreatModes {

  sealed trait Mode

  case object Cautious extends Mode

  case object Fast extends Mode

  /** Mode from the roster read (pure flags for the suite). */
  def decide(hasSlowPrecious: Boolean): Mode =
    if (hasSlowPrecious) Cautious else Fast
}
