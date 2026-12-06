package Micro.Actions.Combat.Maneuvering

import Lifecycle.{PerGame, With}
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Combat.Decisioning.Kiting.KiteEngine

/**
 * One verdict for every run (owner order, Drag_v_Zeal): a spot is
 * either reasonable to run to or it is not. The resource rings, the
 * cluster-middle ban, the wall margin and the dead-end read live in
 * one place, so the unseen-blade dodge and the kite legs cannot drift
 * apart on where safety starts. Pure kernels over explicit reads;
 * the per-game mineral-cluster cache is the only game touch, so the
 * callers keep issuing while this object only answers.
 */
object IsReasonablePositionToRun extends PerGame {

  /** Run spots keep this clearance from minerals, in tiles: above the
   * owner 2.0 floor with margin (the 1v3 pocket wins were tuned on
   * this ring, so the floor stays a floor, not the knob). */
  val mineralClearTiles: Double = 2.1

  /** Run spots keep this clearance from geysers, in tiles: above the
   * owner 3.0 floor with margin, same reason as above. */
  val geyserClearTiles: Double = 3.6

  /**
   * Lookup radius for the resource net, in tiles: the ceiling of the
   * widest ring plus one. A lookup narrower than this (like adjacent9)
   * starves the veto of the far resources it must see, so spots inside
   * the ring pass unpushed - the every-other-time hug.
   */
  val lookupRadiusTiles: Int =
    Math.ceil(Math.max(mineralClearTiles, geyserClearTiles)).toInt + 1

  /** No run spot inside this of a cluster middle, in tiles (owner:
   * never within six tiles of the median of a mineral cluster - the
   * whole pocket reads as banned, not just single-patch rings). */
  val clusterClearTiles: Double = 6.0

  /** Mineral patches link into one cluster inside this, in tiles: one
   * base reads as one cluster, separate bases split (their lines
   * stand a dozen tiles apart). */
  val clusterGapTiles: Double = 5.0

  /** Tile-grid form of the owner 0.8 wall ring: no unwalkable tile in
   * the 3x3 around the spot, so hugging a wall never designates the
   * run. Conservative by construction (it also bans some 0.8-1.5
   * spots) - the safe direction for a veto. */
  val wallRingTiles: Int = 1

  /** Dead-end horizon, in tiles (owner: a blind alley is a spot with
   * nowhere to walk within ten tiles onward - entering means dying). */
  val openHorizonTiles: Double = 10.0

  /** Open rays to count, and how many must stay walkable onward. */
  val openRays: Int = KiteEngine.scanDirs
  val openNeed: Int = 1

  def applies(isLarge: Boolean, flying: Boolean): Boolean =
    isLarge && ! flying

  def clearOfResources(spot: Pixel, minerals: Seq[Pixel], geysers: Seq[Pixel]): Boolean =
    ! minerals.exists(m => spot.pixelDistance(m) < mineralClearTiles * 32.0) &&
    ! geysers.exists(g => spot.pixelDistance(g) < geyserClearTiles * 32.0)

  /**
   * Resource nets (one home for the mineral/gas scan): every run-spot
   * verdict reads the nets around the candidate it judges, never a
   * hull-local one - candidate-local nets never miss the pocket the
   * candidate sits in nor veto on pockets it never visits.
   */
  def netsAround(tile: Tile, radiusTiles: Int): (Seq[Pixel], Seq[Pixel]) = {
    val nearby = tile.tilesInRadius(radiusTiles).view.flatMap(_.units).toSeq
    (nearby.filter(_.unitClass.isMinerals).map(_.pixel),
      nearby.filter(_.unitClass.isGas).map(_.pixel))
  }

  /**
   * Slide the spot off every violated ring along the away-ray (resource
   * to spot): the run direction survives, only the distance grows.
   * Bounded (three passes over a handful of pixels): a settled spot
   * projects onto itself instead of oscillating, and a wedge between
   * two fields still terminates instead of looping.
   */
  def pushClear(spot: Pixel, minerals: Seq[Pixel], geysers: Seq[Pixel]): Pixel = {
    var out = spot
    var guard = 0
    while (guard < 3 && ! clearOfResources(out, minerals, geysers)) {
      val rings = minerals.map(_ -> mineralClearTiles) ++ geysers.map(_ -> geyserClearTiles)
      Maff.minBy(rings)(ring => out.pixelDistance(ring._1)).foreach { case (center, ring) =>
        out = center.project(out, ring * 32.0)
      }
      guard += 1
    }

    out
  }

  /**
   * Single-link mineral clusters over an explicit read (owner,
   * Drag_v_Zeal): patches chaining inside the gap read as one base.
   * Deterministic (sorted input, sorted output), so the middles hold
   * still while the run moves.
   */
  def clusterMinerals(points: Seq[Pixel], gapTiles: Double): Seq[Seq[Pixel]] = {
    val gapPx = gapTiles * 32.0
    val clusters = points.sortBy(p => (p.x, p.y)).foldLeft(Vector.empty[Vector[Pixel]]) { (clusters, p) =>
      val (near, far) = clusters.partition(_.exists(q => p.pixelDistance(q) <= gapPx))
      far :+ (near.flatten :+ p)
    }

    clusters.sortBy(c => (c.head.x, c.head.y)).map(_.toSeq)
  }

  /**
   * Middle mineral of a cluster (owner, Drag_v_Zeal): the medoid - the
   * patch with the least ground to cover to all the others, ties to
   * the lower corner. Clusters always hold a patch, so this never
   * runs empty.
   */
  def medoid(cluster: Seq[Pixel]): Pixel =
    cluster.minBy(p => (cluster.view.map(q => p.pixelDistance(q)).sum, p.x, p.y))

  /** No cluster middle inside the six-tile ban around the spot. */
  def clearOfClusters(spot: Pixel, medoids: Seq[Pixel]): Boolean =
    ! medoids.exists(m => spot.pixelDistance(m) < clusterClearTiles * 32.0)

  /** Wall margin over an explicit read: the whole 3x3 around the spot
   * stays walkable, so the run never parks against a wall. Off-grid
   * neighbors read as walls (a real read says the same through the
   * validity flag), and the grid stays arithmetic on purpose:
   * tilesInRadius filters by map dims, which unit suites never have.
   * Conservative by construction (it also bans some 0.8-1.5 spots) -
   * the safe direction for a veto. */
  def wallMarginClear(spot: Pixel, walkable: Tile => Boolean): Boolean = {
    var dx = -wallRingTiles
    while (dx <= wallRingTiles) {
      var dy = -wallRingTiles
      while (dy <= wallRingTiles) {
        if ( ! walkable(Tile(spot.tx + dx, spot.ty + dy))) return false

        dy += 1
      }
      dx += 1
    }

    true
  }

  /**
   * Onward escape over an explicit read: at least one ring ray stays
   * walkable to the horizon with a component away from the foe, so the
   * spot is a way through, not a way in. The shared fan counts the
   * rays; the foe narrows them to onward ones.
   */
  def openEscape(spot: Pixel, foe: Pixel, walkable: Tile => Boolean): Boolean =
    KiteEngine.escapesFrom(
      spot,
      walkable,
      openRays,
      openHorizonTiles,
      away = Some(((spot.x - foe.x).toDouble, (spot.y - foe.y).toDouble))) >= openNeed

  /**
   * The verdict (owner, Drag_v_Zeal): walkable, off the walls, off the
   * resources, off the cluster middles, with somewhere to walk onward.
   * One method for every run - the unseen-blade dodge and the kite
   * legs read the same answer.
   */
  def check(
    spot: Pixel,
    foe: Pixel,
    walkable: Tile => Boolean,
    minerals: Seq[Pixel],
    geysers: Seq[Pixel],
    medoids: Seq[Pixel]): Boolean =
    walkable(spot.tile) &&
      wallMarginClear(spot, walkable) &&
      clearOfResources(spot, minerals, geysers) &&
      clearOfClusters(spot, medoids) &&
      openEscape(spot, foe, walkable)

  /**
   * Per-game mineral-cluster middles (owner, Drag_v_Zeal): the whole
   * neutral mineral list read once, clustered, reduced to middles.
   * Ground never changes mid-game, so one build per game answers
   * every spot check after it.
   */
  private var medoidsCache: Option[Seq[Pixel]] = None

  /** Memoized middles (no direct suite: the accessor only caches,
   * clusterMinerals/medoid own the pins above, reset clears below). */
  def clusterMedoids: Seq[Pixel] = medoidsCache.getOrElse {
    val out = clusterMinerals(
      With.units.neutral.view.filter(_.unitClass.isMinerals).map(_.pixel).toSeq,
      clusterGapTiles).map(medoid)
    medoidsCache = Some(out)
    out
  }

  override def reset(): Unit = { medoidsCache = None }
}
