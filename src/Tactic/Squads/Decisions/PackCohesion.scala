package Tactic.Squads.Decisions

import Mathematics.Points.Pixel
import Micro.Actions.BehaviorContract
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch
import Utilities.?

/**
 * Pack cohesion (owner order, Crona scatter): the one hard-recall
 * verdict for the whole line - a blade or gun that must abandon its
 * business and walk the centroid now, not when the ground is clear.
 * Five rows, one destination, first row wins:
 * - stick: a small-army blade past two tiles (early zealots never duel alone),
 * - recall: a small-army gun past eight (the early line has no split to hold),
 * - lonely: any warrior past eight with no company inside four,
 * - chain: a blade past one tile from its blades in a real ball
 *   (Steamhammer scatter - four plus zealots never trickle alone),
 * - overmatched: a blade losing its own brawl past five from blades
 *   and pack (small-blade detachments the census rows never see).
 * The soft rally (clear ground only), the vanguard outlier, the
 * battle drift and the close-ranks join keep their own gates beside
 * it - this owns the unconditional walk home, never their frames.
 * Pure rows decide, one shared latch holds - both the march leg and
 * the duel behavior tick the same memory, so the phases never disagree
 * about who walks (rule 11). The walk releases inside a tile and a
 * half of the centroid, never on the entry edge.
 */
object PackCohesion extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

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

  /** Lonely company (F11): this many hulls, self included, nearby means the hull is not alone. */
  val lonelyIncludingSelf: Int = 2

  /** Chain ball, in zealots: past this many blades out the ball never trickles alone. */
  val chainZealots: Int = 3

  /** Chain link, in tiles: a blade further than this from its nearest blade rejoins the ball. */
  val chainMateTiles: Double = 1.0

  /** Close company, in tiles: buddies inside this fight together, never alone. */
  val companyTiles: Double = 1.5

  /** Close company, in warriors (F11): this many hulls (self included) means the hull is not alone. */
  val companyIncludingSelf: Int = 2

  /** Lone-duel window, in tiles: foes and friends inside this decide whether the duel is lost. */
  val brawlTiles: Double = 5.0

  /** Rejoin arrival, in tiles: inside this the hull is home - the walk
    * releases past the entry edge, never on it, so a breathing centroid
    * never trades the walk for a slot mid-stride. Doubles as the chain
    * row's ball gate below, so one number owns every arrival. */
  val rejoinArriveTiles: Double = 1.5

  /**
   * Near warriors (shared counter, rule 11): live warriors within tiles
   * of the hull - one loop for company, brawl and foe reads alike, so
   * no caller drifts into its own radius or membership. Self counts:
   * the hull is its own closest company (lonely means nobody ELSE is
   * near, outmatched counts its own gun in the duel).
   */
  def countNear(center: FriendlyUnitInfo, units: Iterable[UnitInfo], tiles: Double): Int =
    units.count(u => u.alive && u.unitClass.isWarrior && center.tileDistanceCenter(u.pixel) <= tiles)

  /**
   * Hard-recall row (pure flags for the suite): which walk-home rule
   * fires, if any. Retreating hulls walk their own way out, never the
   * centroid - rallying into the line just left feeds the guns just fled.
   * Close company vetoes everything below (owner order, Steamhammer
   * scatter): a hull with a buddy inside a tile and a half duels with
   * it instead of walking home alone. The chain and overmatched rows
   * are ladder-only (UMS lines duel and drill at spacings the leash
   * would mistake for scatter) and the chain row is ball-gated (a blade
   * the ball surrounds is home, however far its nearest blade stands) -
   * the shared arrival doubles as its gate, so the latch holds for it.
   */
  def row(
    isZealot: Boolean,
    isDragoon: Boolean,
    combatUnits: Int,
    distCentroidTiles: Double,
    matesNear4: Int,
    retreating: Boolean,
    zealotsInSquad: Int,
    distZealotMateTiles: Double,
    ladderOnly: Boolean,
    foeNear5: Int,
    friendNear5: Int,
    matesNear15: Int): Option[String] =
    if (retreating) None
    else if (matesNear15 >= companyIncludingSelf) None
    else if (combatUnits <= earlyArmyUnits && isZealot && distCentroidTiles > zealotStickTiles) Some("stick")
    else if (combatUnits <= earlyArmyUnits && isDragoon && distCentroidTiles > dragoonRecallTiles) Some("recall")
    else if (distCentroidTiles > lonelyTiles && matesNear4 < lonelyIncludingSelf) Some("lonely")
    else if (ladderOnly && isZealot && zealotsInSquad > chainZealots && distZealotMateTiles > chainMateTiles && distCentroidTiles > rejoinArriveTiles) Some("chain")
    else if (ladderOnly && isZealot && foeNear5 > friendNear5 && distZealotMateTiles > brawlTiles && distCentroidTiles > brawlTiles) Some("overmatched")
    else None

  /** Hard recall (pure flags over the rows): any row fires, the hull walks. */
  def shouldRejoin(
    isZealot: Boolean,
    isDragoon: Boolean,
    combatUnits: Int,
    distCentroidTiles: Double,
    matesNear4: Int,
    retreating: Boolean,
    zealotsInSquad: Int,
    distZealotMateTiles: Double,
    ladderOnly: Boolean,
    foeNear5: Int,
    friendNear5: Int,
    matesNear15: Int): Boolean =
    row(isZealot, isDragoon, combatUnits, distCentroidTiles, matesNear4, retreating, zealotsInSquad, distZealotMateTiles, ladderOnly, foeNear5, friendNear5, matesNear15).isDefined

  private val rejoinHold = new Latch

  /**
   * Rally anchor (owner order): the median of fighting packmates - a
   * hull with a cooling gun is at the fight, so the walk leads to the
   * front instead of the centroid behind the line. Nobody else fighting
   * cools to the centroid instead - the anchor never strands a lone
   * hull on an empty pixel, and a hull never rallies to itself: a lone
   * blade trading alone still walks the pack, exactly as before. One
   * anchor for both phases (rule 11): the march leg and the duel
   * behavior read this, never their own mates list. Air and ground
   * packs keep their own skies and soil, like the centroids they
   * fall back to.
   */
  def rallyAnchor(squad: Tactic.Squads.Squad, unit: FriendlyUnitInfo): Pixel = {
    val fighting = squad.units.view.filter(o =>
      o != unit && o.alive && o.unitClass.isWarrior && o.flying == unit.flying && o.cooldownLeft > 0).map(_.pixel).toSeq
    if (fighting.isEmpty) ?(unit.flying, squad.centroidAir, squad.centroidGround)
    else medianPixel(fighting)
  }

  /**
   * Component-wise median (pure pixels for the suite): the middle x
   * with the middle y - the upper middle on even counts, deterministic
   * either way. Callers guarantee a non-empty pack; the anchor above
   * owns the empty side.
   */
  def medianPixel(pixels: Seq[Pixel]): Pixel = {
    require(pixels.nonEmpty, "median of no pixels - the anchor owns the empty side")
    val xs = pixels.map(_.x).sorted
    val ys = pixels.map(_.y).sorted
    Pixel(xs(xs.size / 2), ys(ys.size / 2))
  }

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
    retreating: Boolean,
    zealotsInSquad: Int,
    distZealotMateTiles: Double,
    ladderOnly: Boolean,
    foeNear5: Int,
    friendNear5: Int,
    matesNear15: Int): Boolean =
    rejoinHold(
      unitId,
      fires    = shouldRejoin(isZealot, isDragoon, combatUnits, distCentroidTiles, matesNear4, retreating, zealotsInSquad, distZealotMateTiles, ladderOnly, foeNear5, friendNear5, matesNear15),
      releases = distCentroidTiles < rejoinArriveTiles,
      initial  = shouldRejoin(isZealot, isDragoon, combatUnits, distCentroidTiles, matesNear4, retreating, zealotsInSquad, distZealotMateTiles, ladderOnly, foeNear5, friendNear5, matesNear15))
}
