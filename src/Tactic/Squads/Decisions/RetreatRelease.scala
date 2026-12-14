package Tactic.Squads.Decisions

/**
 * Retreat release hysteresis (pure numbers, owner order, BetaStar
 * f18729): the FightOrFlee sim flips Yes/No on noise at parity, and
 * every flip re-arms the whole army bus - the dragoon yo-yos in and
 * out and feeds free shots. Entry stays sharp (a fresh retreat holds
 * at once); release waits for a real advantage: keep holding while
 * below +15%, let go at or past it. The 24f timed hold below still
 * bridges single-frame flicker; this owns the parity stand.
 */
object RetreatRelease {

  /** Stop retreating only at or past this advantage (fifteen percent). */
  val releaseAdvantage: Double = 1.15

  /**
   * Debounced raw vote (pure flags for the suite): a fresh retreat
   * holds at once; a held retreat releases only into +15% or better -
   * a fight verdict at parity or worse keeps walking home.
   */
  def keepHolding(wasHolding: Boolean, rawHold: Boolean, advantageRatio: Double): Boolean =
    rawHold || (wasHolding && advantageRatio < releaseAdvantage)
}
