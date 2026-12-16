package Tactic.Squads.Decisions

/**
 * Regroup guard (owner order): a withdrawing cluster stops
 * running and rebuilds the line only when no enemy reaches
 * any hull even with five spare tiles of reach - inside the
 * band the run continues, because regrouping at spear-point
 * donates the line it just saved. Feed-forward wave returns
 * (rear hulls rejoining the front in eval bands) join this
 * kernel when their consumer lands.
 */
object FeedForward {

  /** Spare reach, in tiles: how far past its own reach an enemy
    * still vetoes the regroup. Paired band with the hold
    * deploy line - one number owns the question. */
  val guardBonusTiles: Double = 5.0

  /** Clear of reach (pure tiles for the suite): the nearest foe
    * stands beyond its own reach plus the guard bonus. */
  def clearOfReach(nearestFoeTiles: Double, foeReachTiles: Double): Boolean =
    nearestFoeTiles > foeReachTiles + guardBonusTiles
}
