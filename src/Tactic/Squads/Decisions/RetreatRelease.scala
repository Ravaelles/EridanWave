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

  /** Home-arrival release, in tiles of ground road: inside eight of the
    * main the hull defends instead of walking - the retreat owns the
    * road home, never the base it reached. */
  val homeArriveTiles: Double = 8.0

  /**
   * Retreat continuation (pure numbers, owner order, BetaStar flap): a
   * held retreat lets go only into a real local edge or at home - below
   * +15% local and further than eight ground tiles out the hull keeps
   * walking instead of turning on a recovered global, re-contacting
   * and re-arming the retreat every few frames.
   */
  def continuesRetreat(advantageRatio: Double, distMainTiles: Double): Boolean =
    advantageRatio < releaseAdvantage && distMainTiles > homeArriveTiles

  /**
   * Debounced raw vote (pure flags for the suite): a fresh retreat
   * holds at once; a held retreat releases only into +15% or better -
   * a fight verdict at parity or worse keeps walking home.
   */
  def keepHolding(wasHolding: Boolean, rawHold: Boolean, advantageRatio: Double, distMainTiles: Double = Double.PositiveInfinity): Boolean =
    rawHold || (wasHolding && continuesRetreat(advantageRatio, distMainTiles))
}
