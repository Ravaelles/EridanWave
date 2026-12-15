package Tactic.Squads.Decisions

import Utilities.Latch

/**
 * Pack cohesion (owner order, Crona scatter): the one hard-recall
 * verdict for the whole line - a blade or gun that must abandon its
 * business and walk the centroid now, not when the ground is clear.
 * Three rows, one destination, first row wins:
 * - stick: a small-army blade past two tiles (early zealots never duel alone),
 * - recall: a small-army gun past eight (the early line has no split to hold),
 * - lonely: any warrior past eight with no company inside four.
 * The soft rally (clear ground only), the vanguard outlier, the
 * battle drift and the close-ranks join keep their own gates beside
 * it - this owns the unconditional walk home, never their frames.
 * Pure rows decide, one shared latch holds - both the march leg and
 * the duel behavior tick the same memory, so the phases never disagree
 * about who walks (rule 11). The walk releases inside a tile and a
 * half of the centroid, never on the entry edge.
 */
object PackCohesion {

  /** Early-army bar, in warriors: at most this many out the line sticks instead of chasing. */
  val earlyArmyUnits: Int = 6

  /** Zealot leash, in tiles: past this from the pack centroid a blade walks home. */
  val zealotStickTiles: Double = 2.0

  /** Dragoon recall, in tiles: past this from the centroid a small-army gun walks home. */
  val dragoonRecallTiles: Double = 8.0

  /** Lonely bar, in tiles: past this from the centroid a warrior needs company. */
  val lonelyTiles: Double = 8.0

  /** Lonely company, in tiles: warriors this close count as the pack around the hull. */
  val lonelyMateTiles: Double = 4.0

  /** Lonely company: this many live warrior mates nearby means the hull is not alone. */
  val lonelyMates: Int = 2

  /** Rejoin arrival, in tiles: inside this the hull is home - the walk
    * releases past the entry edge, never on it, so a breathing centroid
    * never trades the walk for a slot mid-stride. */
  val rejoinArriveTiles: Double = 1.5

  /**
   * Hard-recall row (pure flags for the suite): which walk-home rule
   * fires, if any. Retreating hulls walk their own way out, never the
   * centroid - rallying into the line just left feeds the guns just fled.
   */
  def row(
    isZealot: Boolean,
    isDragoon: Boolean,
    combatUnits: Int,
    distCentroidTiles: Double,
    matesNear4: Int,
    retreating: Boolean): Option[String] =
    if (retreating) None
    else if (combatUnits <= earlyArmyUnits && isZealot && distCentroidTiles > zealotStickTiles) Some("stick")
    else if (combatUnits <= earlyArmyUnits && isDragoon && distCentroidTiles > dragoonRecallTiles) Some("recall")
    else if (distCentroidTiles > lonelyTiles && matesNear4 < lonelyMates) Some("lonely")
    else None

  /** Hard recall (pure flags over the rows): any row fires, the hull walks. */
  def shouldRejoin(
    isZealot: Boolean,
    isDragoon: Boolean,
    combatUnits: Int,
    distCentroidTiles: Double,
    matesNear4: Int,
    retreating: Boolean): Boolean =
    row(isZealot, isDragoon, combatUnits, distCentroidTiles, matesNear4, retreating).isDefined

  private val rejoinHold = new Latch

  /**
   * Latched recall (per-unit state, rule 11): the march leg and the
   * duel behavior tick the same memory, so a hull breathing on an entry
   * edge or read across two phase vintages walks one road home instead
   * of trading the walk for a duel every other frame. Entry is the
   * table above; release is the arrival alone.
   */
  def holdRejoin(
    unitId: Int,
    isZealot: Boolean,
    isDragoon: Boolean,
    combatUnits: Int,
    distCentroidTiles: Double,
    matesNear4: Int,
    retreating: Boolean): Boolean =
    rejoinHold(
      unitId,
      fires    = shouldRejoin(isZealot, isDragoon, combatUnits, distCentroidTiles, matesNear4, retreating),
      releases = distCentroidTiles < rejoinArriveTiles,
      initial  = shouldRejoin(isZealot, isDragoon, combatUnits, distCentroidTiles, matesNear4, retreating))
}
