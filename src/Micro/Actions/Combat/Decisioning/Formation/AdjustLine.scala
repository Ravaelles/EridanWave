package Micro.Actions.Combat.Decisioning.Formation

/**
 * AdjustLine (owner order: never pose ahead of the pack): while the
 * line is still forming, every hull measures its own distance to the
 * nearest foe against the squad average. A hull more than a tolerance
 * ahead of the average walks straight back to average-minus-tolerance
 * instead of posing out front alone - the line converges instead of
 * donating its vanguard, and the drill still owns hulls that are
 * behind. Pure numbers for the suite; the formation behavior feeds it
 * live gaps and walks the step it answers.
 */
object AdjustLine {

  /** Line tolerance, in tiles: inside this of the average a hull holds its ground. */
  val toleranceTiles: Double = 0.2

  /**
   * Anchor reach, in tiles (owner order): a tracked foe inside this
   * still binds the line - the vanguard aligns to the pack the moment
   * the enemy is tracked, never only once it walks into sight. Past it
   * the march owns the walk; hulls at map distance never dress to
   * ghosts.
   */
  val anchorTiles: Double = 20.0

  /**
   * In anchor reach (pure tiles for the suite): the tracked gap that
   * still binds the hull. Past twenty tiles the leg stands down.
   */
  def inAnchorReach(ownTiles: Double): Boolean = ownTiles <= anchorTiles

  /**
   * Ahead of the line past tolerance (pure tiles for the suite): the
   * hull must yield. Exactly at tolerance (or behind) it holds - no
   * flap on the boundary.
   */
  def shouldYield(ownTiles: Double, avgTiles: Double, toleranceTiles: Double = AdjustLine.toleranceTiles): Boolean =
    avgTiles - ownTiles > toleranceTiles

  /**
   * Backward step, in tiles (pure tiles for the suite): land exactly on
   * average-minus-tolerance, never forward. A hull exactly at tolerance
   * steps zero; anything behind steps zero too.
   */
  def fallbackTiles(ownTiles: Double, avgTiles: Double, toleranceTiles: Double = AdjustLine.toleranceTiles): Double =
    math.max(0.0, avgTiles - ownTiles - toleranceTiles)
}
