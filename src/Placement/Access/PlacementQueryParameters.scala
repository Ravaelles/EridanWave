package Placement.Access

import Information.Geography.Types.{Base, Zone}
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Tile
import Placement.Access.PlaceLabels.{Important, PlaceLabel, Unimportant}
import ProxyBwapi.UnitClasses.UnitClass
import Utilities.?

class PlacementQueryParameters {
  var width     : Option[Int]       = None
  var height    : Option[Int]       = None
  var building  : Option[UnitClass] = None
  var labelYes  : Seq[PlaceLabel]   = Seq.empty
  var labelNo   : Seq[PlaceLabel]   = Seq.empty
  var zone      : Seq[Zone]         = Seq.empty
  var base      : Seq[Base]         = Seq.empty
  var tile      : Seq[Tile]         = Seq.empty
  // Keep-off anchors (choke centers): every entry bans the
  // Chebyshev disc below its radius, same cheap metric as nearTile.
  var farTiles  : Seq[(Tile, Int)]  = Seq.empty
  // Euclidean keep-offs (owner order 2026-12-30): true center
  // distances - base-defense cannons stand at least 5.5 tiles
  // apart, a fractional line the Chebyshev disc cannot draw.
  var farEuclideanTiles: Seq[(Tile, Double)] = Seq.empty

  private def repr[T](name: String, values: Iterable[T]): String = if (values.isEmpty) "" else f"$name(${values.mkString(" ")})"
  override def toString: String = f"PQP: ${repr("Width", width)} ${repr("Height", height)} ${repr("Bldg", building)} ${repr("Yes", labelYes)} ${repr("No", labelNo)} ${repr("Zone", zone)} ${repr("Base", base)} ${repr("Tile", tile)} ${repr("Far", farTiles)} ${repr("FarEuclid", farEuclideanTiles)}".replaceAll("  ", " ")

  // Consistent with equals above (label sets hash order-free via
  // toSet; the rest are ordered Seqs compared as given).
  override def hashCode: Int =
    Seq(width, height, building, labelYes.toSet, labelNo.toSet, zone, base, tile, farTiles, farEuclideanTiles).hashCode()

  // Required for Produce to match requests against existing production
  override def equals(other: Any): Boolean = {
    if ( ! other.isInstanceOf[PlacementQueryParameters]) return false
    val otherParameters = other.asInstanceOf[PlacementQueryParameters]
    if (width     != otherParameters.width)                     return false
    if (height    != otherParameters.height)                    return false
    if (building  != otherParameters.building)                  return false
    if ( ! labelYes.forall(otherParameters.labelYes.contains))  return false
    if ( ! otherParameters.labelYes.forall(labelYes.contains))  return false
    if ( ! labelNo.forall(otherParameters.labelNo.contains))    return false
    if ( ! otherParameters.labelNo.forall(labelNo.contains))    return false
    if ( ! zone.forall(otherParameters.zone.contains))          return false
    if ( ! otherParameters.zone.forall(zone.contains))          return false
    if ( ! base.forall(otherParameters.base.contains))          return false
    if ( ! otherParameters.base.forall(base.contains))          return false
    if ( ! tile.forall(otherParameters.tile.contains))          return false
    if ( ! otherParameters.tile.forall(tile.contains))          return false
    if (farTiles != otherParameters.farTiles)                   return false
    if (farEuclideanTiles != otherParameters.farEuclideanTiles) return false

    true
  }

  private val acceptOver: Double = 0.99

  protected def scoreImportance(foundation: Foundation): Double = {
    var i = 0
    while (i < foundation.point.requirement.labels.length) {
      if (foundation.point.requirement.labels(i) == Important) {
        return 1.2
      } else if (foundation.point.requirement.labels(i) == Unimportant) {
        return 1.0
      }
      i += 1
    }
    1.0
  }

  protected def scoreWidth(foundation: Foundation): Double = {
    if (width.isEmpty) return 1.0
    if (foundation.point.requirement.width == width.get) return 1.25
    if (foundation.point.requirement.width >  width.get) return 1.0
    0.0
  }

  protected def scoreHeight(foundation: Foundation): Double = {
    if (height.isEmpty) return 1.0
    if (foundation.point.requirement.height == height.get) return 1.25
    if (foundation.point.requirement.height >  height.get) return 1.0
    0.0
  }

  protected def scoreBuilding(foundation: Foundation): Double = {
    val foundationBuildings = foundation.point.requirement.buildings
    // Request building     -> Has right building : Accept & prefer
    // Request building     -> Has wrong building : Reject hard
    // Request building     -> Lacks building     : Reject
    // Request no building  -> Has building       : Accept
    // Request no building  -> Lacks building     : Accept & prefer
          if (building.exists(foundationBuildings.contains))        2.0
    else  if (building.isDefined && foundationBuildings.nonEmpty) - 1.0
    else  if (building.isDefined)                                   0.0
    else  if (foundationBuildings.nonEmpty)                         1.0
    else                                                            2.0
  }

  protected def scoreLabelYes(foundation: Foundation): Double = {
    if (labelYes.isEmpty) return 1.0
    val length = labelYes.length
    var count = 0
    var i = 0
    while (i < length) {
      var j = 0
      while  (j < foundation.point.requirement.labels.length) {
        if (labelYes(i) == foundation.point.requirement.labels(j)) {
          count += 1
        }
        j += 1
      }
      i += 1
    }
    ?(count >= length, 1.0, 0.25) * count / length
  }

  protected def scoreLabelNo(foundation: Foundation): Double = {
    if (labelNo.isEmpty) return 1.0
    val length = labelNo.length
    var count = 0
    var i = 0
    while (i < length) {
      var j = 0
      while  (j < foundation.point.requirement.labels.length) {
        if (labelNo(i) == foundation.point.requirement.labels(j)) {
          count += 1
        }
        j += 1
      }
      i += 1
    }
    ?(count == 0, 1.0, 0.25) * (length - count) / length
  }

  private val inv256x32 = 1.0 / 256.0 / 32.0
  protected def scoreZone(foundation: Foundation): Double = {
    if (zone.isEmpty) return 1.0
    if (zone.contains(foundation.tile.zone)) return 1.0
    lazy val foundationTileZone = foundation.tile.zone
    val distancePixels = zone.view.map(_.groundPixelsToZones(foundationTileZone)).max
    0.25 * Maff.clamp(1 - distancePixels * inv256x32, 0.0, 1.0)
    //?(foundation.tile.metro.exists(m => zone.exists(_.metro.contains(m))), 0.75, 0.25) * Maff.clamp(1 - distancePixels * inv256x32, 0.0, 1.0)
  }
  protected def scoreBase(foundation: Foundation): Double = {
    if (base.isEmpty) return 1.0
    if (base.exists(foundation.tile.base.contains)) return 1.0
    lazy val foundationTileZone = foundation.tile.zone
    val distancePixels = foundation.tile.base
      .map(fb => base.view.map(_.groundPixelsToBases(fb)))
      .getOrElse(base.view.map(_.groundPixelsToZones(foundationTileZone)))
      .max
    0.25 * Maff.clamp(1 - distancePixels * inv256x32, 0.0, 1.0)
  }

  protected def scoreTile(foundation: Foundation): Double = {
    if (tile.isEmpty) return 1.0
    if (tile.contains(foundation.tile)) return 1.0
    Maff.clamp(0.25 * Maff.nanToOne(With.mapTileWidth.toDouble / tile.map(_.groundTiles(foundation.tile)).min), 0.0, 0.25)
  }

  protected def acceptWidth     (foundation: Foundation): Boolean = scoreWidth(foundation)    > acceptOver
  protected def acceptHeight    (foundation: Foundation): Boolean = scoreHeight(foundation)   > acceptOver
  protected def acceptBuilding  (foundation: Foundation): Boolean = scoreBuilding(foundation) > acceptOver
  protected def acceptLabelYes  (foundation: Foundation): Boolean = scoreLabelYes(foundation) > acceptOver
  protected def acceptLabelNo   (foundation: Foundation): Boolean = scoreLabelNo(foundation)  > acceptOver
  protected def acceptZone      (foundation: Foundation): Boolean = scoreZone(foundation)     > acceptOver
  protected def acceptBase      (foundation: Foundation): Boolean = scoreBase(foundation)     > acceptOver
  protected def acceptTile      (foundation: Foundation): Boolean = scoreTile(foundation)     > acceptOver

  def score(foundation: Foundation): Double = (
      1   * scoreImportance(foundation)
    + 1   * scoreWidth(foundation)
    + 1   * scoreHeight(foundation)
    + 1   * scoreLabelYes(foundation)
    + 1   * scoreLabelNo(foundation)
    + 5   * scoreZone(foundation)
    + 9   * scoreBase(foundation)
    + 0.5 * scoreBuilding(foundation)
    + 1   * scoreTile(foundation)
  )

  // Hard radius around an anchor tile. Chebyshev keeps it cheap: no path
  // queries and no pathfinding cost in the per-frame placement sweep.
  // Wall-ins, town halls and gas are exempt (see farBanApplies).
  protected def acceptFar(foundation: Foundation): Boolean =
    ! PlacementQueryParameters.farBanApplies(labelYes, building) || (
      farTiles.forall {
        case (anchor, tiles) => PlacementQueryParameters.farEnough(foundation.tile.tileDistanceChebyshev(anchor), tiles)
      }
      && farEuclideanTiles.forall {
        case (anchor, tiles) => PlacementQueryParameters.euclideanFarEnough(
          foundation.tile.center.pixelDistance(anchor.center) * Maff.inv32, tiles)
      })

  def accept(foundation: Foundation): Boolean = (
    acceptWidth(foundation)
    && acceptHeight(foundation)
    && acceptLabelYes(foundation)
    && acceptLabelNo(foundation)
    && acceptZone(foundation)
    && acceptBase(foundation)
    && acceptBuilding(foundation)
    && acceptTile(foundation)
    && acceptFar(foundation))

  def audit(foundation: Foundation): (Foundation, Double, Double, Double, Double, Double, Double, Double, Double, Double, Double) = (
    foundation,
    score(foundation),
    scoreImportance(foundation),
    scoreWidth(foundation),
    scoreHeight(foundation),
    scoreLabelYes(foundation),
    scoreLabelNo(foundation),
    scoreZone(foundation),
    scoreBase(foundation),
    scoreBuilding(foundation),
    scoreTile(foundation))
}

object PlacementQueryParameters {

  /** Keep-off boundary (pure kernel for the suite): a foundation
    * at least minimumTiles (Chebyshev) from the anchor is far enough. */
  def farEnough(distanceTiles: Int, minimumTiles: Int): Boolean =
    distanceTiles >= minimumTiles

  /** Euclidean keep-off boundary (pure kernel for the suite):
    * true center distance in tiles against a fractional line. */
  def euclideanFarEnough(distanceTiles: Double, minimumTiles: Double): Boolean =
    distanceTiles >= minimumTiles

  /** Whether the choke keep-off binds this query at all (pure kernel
    * for the suite): wall-ins live on the choke, town halls anchor
    * expansions, and gas sits on its geyser - all three dodge. Read
    * at accept time because callers set the Wall label only after
    * construction (resetDefaults cannot see it). */
  def farBanApplies(labelYes: Seq[PlaceLabels.PlaceLabel], building: Option[UnitClass]): Boolean =
    ! labelYes.contains(PlaceLabels.Wall) &&
    ! labelYes.contains(PlaceLabels.TownHall) &&
    ! building.exists(_.isGas)
}
