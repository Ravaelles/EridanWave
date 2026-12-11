package Micro.Actions.Combat.Decisioning.Formation

/**
 * Step back into line (owner order: never pose ahead of the pack):
 * while the line is still forming, every hull measures its own
 * distance to the nearest foe against the squad average. A hull more
 * than a tolerance ahead of the average walks straight back to
 * average-minus-tolerance instead of posing out front alone - the
 * line converges instead of donating its vanguard. Pure numbers for
 * the suite; the formation behavior feeds it live gaps and walks the
 * step it answers. The walk-up half died with the dress walk (owner
 * order: slots own the feet now) - this object only ever steps back.
 */
object AdjustLineBack {

  /** Line tolerance, in tiles: inside this of the average a hull holds its ground. */
  val toleranceTiles: Double = 0.2

  /** Vanguard gate (owner order, 15Drag_v_16Drag): a hull must stand
    * over half a tile ahead of its average to yield - posing inside
    * half a tile is the line breathing, not a donation. Six guns never
    * back from one blade again. Narrower than the step below, so one
    * step always clears the gate and the fallback self-terminates
    * instead of moonwalking the chase. */
  val vanguardGateTiles: Double = 0.5

  /** Vanguard fallback ratio (owner order, 15Drag_v_16Drag): an ahead
    * hull yields this share of its lead, never more - the line keeps
    * marching at fifteen percent while the vanguard rejoins it, so
    * falling back never grows the average gap to the enemy. Small
    * leads clear in one step, huge ones decay geometrically instead
    * of moonwalking the chase.
    */
  val vanguardFallbackRatio: Double = 0.85

  /**
   * Yield step (pure tiles for the suite, owner order,
   * 15Drag_v_16Drag): a hull over half a tile ahead yields
   * eighty-five percent of its lead. The walk-up half is the forward
   * twin's - this branch only ever steps back.
   */
  def yieldStep(ownTiles: Double, avgTiles: Double): Double =
    math.min(0.0, -vanguardFallbackRatio * (avgTiles - ownTiles))

  /**
   * Backward step, in tiles (pure tiles for the suite): land exactly on
   * average-minus-tolerance, never forward. A hull exactly at tolerance
   * steps zero; anything behind steps zero too.
   */
  def fallbackTiles(ownTiles: Double, avgTiles: Double, toleranceTiles: Double = AdjustLineBack.toleranceTiles): Double =
    math.max(0.0, avgTiles - ownTiles - toleranceTiles)
}
