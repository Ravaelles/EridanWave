package Micro.Actions.Combat.Decisioning.Formation

/**
 * Single-rank crescent (owner order, 15Drag_v_16Drag): one shared
 * anchor - the nearest enemy to the pack - and one arc at twelve and
 * a half tiles, never a blob around the nearest foe and never a
 * second rank behind the line. Slots spread by even arc steps around
 * the anchor-to-pack bearing, so neighbors stand shoulder to
 * shoulder with the same gap everywhere; hulls take slots in tangent
 * order and never cross. Pure numbers for the suite; the dress leg
 * feeds live gaps and walks the slots it answers.
 */
object CrescentLine {

  /** Inner edge of the ordered band, in tiles. */
  val innerTiles: Double = 10.0

  /** Rank radius, in tiles: the middle of the ordered band. */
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

  /** Outer edge of the ordered band, in tiles. */
  val outerTiles: Double = 15.0

  /** Neighbor step, in tiles: a dragoon footprint plus a lane. */
  val spacingTiles: Double = 1.5

  /** Closing margin, in tiles: the rank walks this inside the pack gap,
    * so slots are always a direction, never a destination. */
  val closeMarginTiles: Double = 1.0

  /** Rank floor for guns, in tiles (owner order, 15Drag_v_16Drag):
    * the arc never stands a firing line inside this of the anchor - a
    * rank dressed under the enemy's reach donates the line instead of
    * receiving the charge. Nine for Protoss guns: the line stands a
    * full three past max range instead of trading at its edge. A/B
    * verdict on ZealDrag (WITH 0-3 k11 vs WITHOUT 1-2 k20): the ten-tile
    * standoff donated the race without buying anything, so the nine-tile
    * floor stands. */
  val rangedFloorTiles: Double = 9.0

  /** Rank floor for blades, in tiles (owner order, 15Drag_v_16Drag):
    * the arc never collapses its blades onto the anchor - a rank
    * smaller than this balls up instead of lining out. Contact itself
    * still belongs to the duel, never to the dress. */
  val meleeFloorTiles: Double = 4.0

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

  /**
   * Crescent slots (pure pixels for the suite): count points on the
   * circle of radiusTiles around the anchor, centered on the
   * anchor-to-facing bearing, stepping spacingTiles of arc per slot.
   * Facing on the anchor reads as angle zero instead of crashing.
   */
  def slots(
    anchor: (Double, Double),
    facing: (Double, Double),
    count: Int,
    radiusTiles: Double = radiusTiles,
    spacingTiles: Double = spacingTiles): Seq[(Double, Double)] = {
    if (count <= 0) return Seq.empty

    val dx = facing._1 - anchor._1
    val dy = facing._2 - anchor._2
    val center = if (dx == 0.0 && dy == 0.0) 0.0 else math.atan2(dy, dx)
    val radiusPx = radiusTiles * 32.0
    val step = spacingTiles / radiusTiles
    (0 until count).map(i => {
      val angle = center + (i - (count - 1) / 2.0) * step
      (anchor._1 + radiusPx * math.cos(angle), anchor._2 + radiusPx * math.sin(angle))
    })
  }
}
