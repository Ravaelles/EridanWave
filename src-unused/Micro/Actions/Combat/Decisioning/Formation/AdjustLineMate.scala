package Micro.Actions.Combat.Decisioning.Formation

/**
 * Mate-close step (pure tiles for the suite, owner order, 4+3Zeal):
 * a hull past the band walks the excess toward its nearest mate,
 * landing on the band edge instead of stacking into it - the step
 * self-terminates the way the yield and advance steps do. Edge
 * distance: centers never fit tighter than the hulls themselves.
 */
object AdjustLineMate {

  /**
   * Mate-close step (pure tiles for the suite): the excess past the
   * band, never negative - inside the band the hull holds its pixel.
   */
  def closeStep(ownTiles: Double, bandTiles: Double): Double =
    math.max(0.0, ownTiles - bandTiles)
}
