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

  /** Outer edge of the ordered band, in tiles. */
  val outerTiles: Double = 15.0

  /** Neighbor step, in tiles: a dragoon footprint plus a lane. */
  val spacingTiles: Double = 1.5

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
