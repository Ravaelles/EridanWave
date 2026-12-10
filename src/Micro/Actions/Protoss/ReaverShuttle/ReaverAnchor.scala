package Micro.Actions.Protoss.ReaverShuttle

import Mathematics.Maff
import Mathematics.WoundMargin

/**
 * Reaver pack anchor (no game access): a slow hull never stands ahead
 * of its own pack - ahead of the centroid it is a free kill, behind it
 * it is a volley. Distances are ground tiles to our main, so the anchor
 * holds across chokes and ramps, not through them. The wound penalty
 * pulls a hurt hull further back: fresh hulls hold the centroid line,
 * dying ones keep up to four tiles closer to home.
 */
object ReaverAnchor {

  /** Extra fallback of a fully wounded hull, in tiles. */
  val woundPenaltyTiles: Double = 4.0

  /** Furthest ground-tiles-to-main the hull may hold: the pack line minus the wound penalty. */
  def maxAdvanceTiles(armyMainTiles: Double, wound01: Double): Double =
    armyMainTiles - WoundMargin(0.0, woundPenaltyTiles).tiles(wound01)

  /** True while the hull stands further from home than the pack allows. */
  def beyondAnchor(reaverMainTiles: Double, armyMainTiles: Double, wound01: Double): Boolean =
    reaverMainTiles > maxAdvanceTiles(armyMainTiles, wound01)

  def shouldBackToPack(reaverMainTiles: Double, armyMainTiles: Double, wound01: Double): Boolean =
    beyondAnchor(reaverMainTiles, armyMainTiles, Maff.clamp01(wound01))

  /**
   * Harmless radius, in tiles (owner order): with no enemy ground
   * weapon inside eleven tiles a Reaver holds and shoots instead of
   * withdrawing - there is nothing to retreat from. PvP/PvZ only:
   * Terran siege outranges the radius, so the tank legs keep their
   * withdrawals there.
   */
  val harmlessTiles: Double = 11.0

  /** True while no enemy ground weapon stands inside the harmless radius (pure tiles for the suite). */
  def harmlessNeighborhood(enemyIsProtoss: Boolean, enemyIsZerg: Boolean, nearestGroundThreatTiles: Double): Boolean =
    (enemyIsProtoss || enemyIsZerg) && nearestGroundThreatTiles > harmlessTiles

  /**
   * Fresh-hull floor, in shields (owner order): a Reaver missing this
   * many shields or fewer never withdraws - fresh hulls hold and shoot,
   * only holed ones walk home, back off or rejoin the army. Pair rides,
   * boards and the static keep-off keep their own game; this owns only
   * the withdrawals.
   */
  val freshShieldWound: Int = 38

  /** True while the hull is fresh enough to hold instead of withdrawing (pure shields for the suite). */
  def freshHullHolds(shieldWound: Int): Boolean =
    shieldWound <= freshShieldWound
}
