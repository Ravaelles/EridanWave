package Micro.Actions.Combat.Decisioning.Formation

/**
 * Step up to the line (owner order, 15Drag_v_16Drag): the line forms
 * a crescent around the enemy centroid, never a blob around the
 * nearest foe - hulls behind the average walk forward their excess
 * plus a tenth, so the line breathes instead of sticking a tile out.
 * Pure numbers for the suite; the formation behavior feeds it live
 * gaps and walks the step it answers. The yield half lives in
 * AdjustLineBack - this object only ever steps forward.
 */
object AdjustLineForward {

  /** Vanguard forward nudge, in tiles: a hull walking up to the line
    * overshoots its excess by this, so the line breathes instead of
    * sticking a tile out. */
  val vanguardForwardTiles: Double = 0.1

  /**
   * Advance step (pure tiles for the suite, owner order,
   * 15Drag_v_16Drag): a hull behind the average walks forward its
   * excess plus the nudge. The yield half is the back twin's - this
   * branch only ever steps forward.
   */
  def advanceStep(ownTiles: Double, avgTiles: Double): Double =
    math.max(0.0, (ownTiles - avgTiles) + vanguardForwardTiles)
}
