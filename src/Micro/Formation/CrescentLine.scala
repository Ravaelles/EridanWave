package Micro.Formation

/**
 * Closing-rank radius kernels (owner order, ported from
 * f/dropped-messy-2026 CrescentLine): the formation dresses at the
 * pack's CURRENT average distance to the enemy anchor, walked down
 * as the pack advances - slots are a direction, never a destination
 * the pack chases from behind. Pure numbers for the suite; the slot
 * arc machinery stays FormationStandard's own.
 */
object CrescentLine {

  /** Rank radius, in tiles: the far edge of the ordered band. */
  val radiusTiles: Double = 12.5

  /** Siege standoff radius, in tiles: a rank at twelve and a half sits
    * inside siege shells, so against sieged tanks the arc moves out
    * past their range instead of dressing under fire. */
  val siegeRadiusTiles: Double = 15.5

  /**
   * Rank radius per enemy (pure flags for the suite, owner order):
   * same crescent, different radius - sieged tanks outrange the
   * default rank, so the arc dresses outside their shells.
   */
  def rankRadius(enemySiegedTanks: Boolean): Double =
    if (enemySiegedTanks) siegeRadiusTiles else radiusTiles

  /** Formation distance, in tiles (owner order): dress the line once a
    * seen enemy stands inside it - fifteen against Terran siege tanks
    * (their shells outrange the line), twelve against everyone else.
    * Farther out the march owns the walk. */
  def formationRangeTiles(terranSieged: Boolean): Double =
    if (terranSieged) 15.0 else 12.0

  /** Closing margin, in tiles: the rank walks this inside the pack gap,
    * so slots are always a direction, never a destination. */
  val closeMarginTiles: Double = 1.0

  /** Rank floor for guns, in tiles (owner order, 16Drag, override of
    * the ZealDrag-kept nine): the arc never stands a firing line inside
    * eleven of the anchor - the nine-tile line dressed under reaching
    * fire and lost the mirror grind, so the rank moves two tiles out.
    * Watch: the ZealDrag A/B kept nine (ten donated), revisit if the
    * eleven-tile line yields the grind without buying anything. */
  val rangedFloorTiles: Double = 11.0

  /** Rank floor for blades, in tiles (owner order, raised 2026-12-21
    * from the old branch's four): the arc never dresses closer than
    * the universal ten-tile minimum from the enemy anchor, melee
    * included - blades dress at range and let contact belong to
    * the duel, exactly like guns. */
  val meleeFloorTiles: Double = 10.0

  /**
   * Pack gap to the anchor (pure pixels for the suite): the average
   * mate distance to the enemy anchor, never the pack spread - the
   * arc walks down at the enemy instead of pinning to the floor.
   */
  def packGapToAnchor(mates: Seq[(Double, Double)], anchor: (Double, Double)): Double = {
    if (mates.isEmpty) return 0.0

    mates.map { case (x, y) => math.hypot(x - anchor._1, y - anchor._2) / 32.0 }.sum / mates.size
  }

  /**
   * Closing rank radius (pure tiles for the suite): the arc radius for
   * this frame - the walk-down rank while far, then a tile inside the
   * pack gap, floored at the anchor floor. A dressed line with no
   * contact walks its arc down at the enemy instead of posing: the arc
   * is the advance while the squad forms, so banning duel-walks out of
   * the forming line never strands it. Floored at the ranged/melee
   * anchor floor instead of the duel ring, so the line never dresses
   * under the enemy's reach.
   */
  def closingRadius(
    avgGapTiles: Double,
    radiusTiles: Double = radiusTiles,
    closeMarginTiles: Double = closeMarginTiles,
    floorTiles: Double = rangedFloorTiles): Double =
    math.min(radiusTiles, math.max(avgGapTiles - closeMarginTiles, floorTiles))
}
