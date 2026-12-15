package Tactic.Squads.Decisions

import Utilities.Latch

/**
 * Reinforcement en route (owner order): a fresh hull far from its pack
 * is travelling, not forming - until it arrives it only survives,
 * retreats and walks to the pack: no drill slots, no dress holds, no
 * rear-rank poses, no duel closes. One latched verdict, two readers:
 * the march ticks it once per frame in MarchTerminus, the fight
 * snapshot peeks it (peek never moves the latch), so the legs and the
 * duel kernel never disagree about who owns the frame (rule 11).
 *
 * Distances reuse the rally precedents instead of inventing new ones:
 * entry past eight tiles mirrors SquadRally.rallyFarTiles (the far-pack
 * clamp edge), release inside six mirrors SquadRally.rallyArriveTiles
 * (the rally arrival). A hull breathing between the two edges holds
 * its side - the walk-stop-walk flap this replaces was exactly that.
 * Pure thresholds below decide; the latch only holds.
 */
object Reinforcement {

  /** Entry, in tiles from the pack centroid: past this the hull is en route. */
  val enterTiles: Double = SquadRally.rallyFarTiles

  /** Release, in tiles from the pack centroid: inside this the hull has arrived. */
  val exitTiles: Double = SquadRally.rallyArriveTiles

  /** Has a pack to join (pure flag for the suite): squadless hulls never join anything. */
  def hasPack(squadless: Boolean): Boolean = ! squadless

  /** En-route entry (pure tiles for the suite): strictly past the far edge. */
  def enters(distCentroidTiles: Double): Boolean = distCentroidTiles > enterTiles

  /** Arrival release (pure tiles for the suite): strictly inside the arrival edge. */
  def exits(distCentroidTiles: Double): Boolean = distCentroidTiles < exitTiles

  private val joining = new Latch

  /**
   * Latched en-route verdict (per-unit state): the march ticks it once
   * per frame with the pack-centroid distance; squadless frames release
   * it (fires nothing, releases on no-pack), so a hull between packs
   * never carries a stale hold. Fresh ids start wherever the distance
   * says (initial mirrors enters).
   */
  def held(unitId: Int, squadless: Boolean, distCentroidTiles: Double): Boolean =
    joining(
      unitId,
      fires    = hasPack(squadless) && enters(distCentroidTiles),
      releases = squadless || exits(distCentroidTiles),
      initial  = hasPack(squadless) && enters(distCentroidTiles))

  /** Read-only peek (no vote): what the latch holds for this key now,
    * without moving it - the fight snapshot reads it, the march owns it. */
  def peek(unitId: Int): Boolean = joining.peek(unitId)
}
