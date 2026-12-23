package Micro.Actions.Scouting

import Debugging.Probe
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Agency.Commander
import Micro.Targeting.SearchSpots
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import scala.collection.mutable

/**
 * UMS endgame search (owner order 2026-12-23, ported from the old
 * branch's SearchBehavior core): on scenario maps only, when no
 * enemy position is known anywhere (no live-tracked enemy), warriors
 * stop standing in Fight with nobody to shoot and go looking -
 * last-known enemy spots first (halves of the pack), reachable
 * unexplored ground after that. Every picked spot needs a land road
 * (region reachability, the same guarantee Target's ground-path
 * gate reads): a guaranteed-reachable goal, never a wall to hang on.
 *
 * Slot: Agent.execute pre-gate below Combat.tryDodge (storm dodge
 * still owns its frame first) and above the whole intent/Fight
 * chain - with nothing known there is no duel to protect, and the
 * map only concludes when the last enemy is found and killed.
 * Stateless fights are untouched: visible or live-tracked contact
 * turns the gate off and the duel owns the frame outright. The
 * squad-level HuntContact march (SquadAttack) still owns fresh
 * fogged contact; this owns the nothing-known case it never
 * reached. Adaptation notes: no HuntBehavior/PerGame in this tree,
 * so the gate is the strict no-known-enemy one (no fresh/stuck
 * side entries, the old contact-history requirement kept), and
 * reachability is BroodWarGroundDistance's region check instead
 * of a tile pathfind.
 */
object UmsSearch {

  /** Opening grace, in game seconds (owner order 2026-12-23):
    * the search never fires inside the first fifteen seconds -
    * blind openings belong to the march/duel, whatever contact
    * history says. */
  val minGameSeconds: Double = 15.0

  /** Latched spot hold, in frames, before the line re-picks. */
  val searchHoldFrames: Int = 480

  /** Latched spot arrival, in tiles: this close counts as checked. */
  val searchArriveTiles: Double = 2.0

  /** Checked-spot tabu, in frames: an arrived or busted spot stays
    * out of every pick for two hold windows, so arrival means
    * coverage and the sweep must move on. */
  val tabuFrames: Int = 960

  /** Sample count per roam pick: fifty random tiles per pick. */
  val roamSamples: Int = 50

  // Latched spots and checked tiles by unit (reset per game from
  // CherryVis.initialize, the diagnostics reset seam).
  private val searchSpots = mutable.HashMap[Int, (Pixel, Int, Boolean)]()
  private val tabuTiles = mutable.HashMap[Int, ((Int, Int), Int)]()

  def reset(): Unit = {
    searchSpots.clear()
    tabuTiles.clear()
  }

  /** The gate (pure flags for the suite): UMS only, mobile warriors
    * (reavers keep the pair doctrine), contact history exists (a
    * blind opening never roams), past the fifteen-second opening
    * grace, and zero known enemies. */
  def shouldSearch(
    umsMode: Boolean,
    isWarrior: Boolean,
    isReaver: Boolean,
    canMove: Boolean,
    loaded: Boolean,
    hasHistory: Boolean,
    anyKnownEnemy: Boolean,
    gameSeconds: Double): Boolean =
    umsMode && isWarrior && ! isReaver && canMove && ! loaded && hasHistory && ! anyKnownEnemy && gameSeconds > minGameSeconds

  /** Latch release (pure flags): arrival, a visibly empty spot, or
    * the hold outliving its window - never mere flicker. */
  def latchReleased(arrived: Boolean, busted: Boolean, heldFrames: Int): Boolean =
    arrived || busted || heldFrames > searchHoldFrames

  /** Tabu read (pure flags): an unexpired arrival blocks the tile. */
  def tabuBlocks(expiryFrame: Int, nowFrame: Int): Boolean =
    nowFrame < expiryFrame

  /** Spot reachability (pure flags): fliers check everything,
    * ground hulls need a land road (region reachability). */
  def walkdownReachable(isFlying: Boolean, reachableRegion: Boolean): Boolean =
    isFlying || reachableRegion

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.ready) return false

    val gate = shouldSearch(
      umsMode        = With.umsMode,
      isWarrior      = unit.unitClass.isWarrior,
      isReaver       = Protoss.Reaver(unit),
      canMove        = unit.canMove,
      loaded         = unit.loaded,
      hasHistory     = With.umsMode && With.units.everEnemy.nonEmpty,
      anyKnownEnemy  = With.umsMode && With.units.enemy.exists(e => e.alive && e.likelyStillThere),
      gameSeconds    = With.frame / 24.0)
    if ( ! gate) {
      searchSpots.remove(unit.id)

      return false
    }

    // Latched spot maintenance: release on arrival, on a visibly
    // empty spot, or when the hold outlives its window; arrived and
    // busted spots tabu so the re-pick moves on instead of re-latching.
    searchSpots.get(unit.id).foreach { case (pixel, frame, _) =>
      val arrived = unit.pixelDistanceCenter(pixel) <= searchArriveTiles * 32.0
      val foesNearSpot = With.units.enemy.count(e =>
        e.alive && e.totalHealth >= 1 && e.pixelDistanceCenter(pixel) <= SearchSpots.bustTiles * 32.0)
      val busted = SearchSpots.spotBusted(pixel.visible, foesNearSpot)
      if (latchReleased(arrived = arrived, busted = busted, heldFrames = With.frame - frame)) {
        searchSpots.remove(unit.id)
        if (arrived || busted) tabuTiles(unit.id) = ((pixel.tile.x, pixel.tile.y), With.frame + tabuFrames)
      }
    }

    val held = searchSpots.get(unit.id)
    val spot = held.map { case (pixel, _, _) => (pixel, "held") }.orElse(pickSpot(unit))
    spot match {
      case None =>
        searchSpots.remove(unit.id)

        false
      case Some((pixel, where)) =>
        if (held.isEmpty) searchSpots(unit.id) = (pixel, With.frame, where == "roam")
        if ((With.frame + unit.id) % 96 == 0)
          Probe.note("Search", unit.id, s"$where at=${pixel.x},${pixel.y}")
        unit.agent.act("Search")
        unit.agent.toAttack = None
        unit.agent.decision.set(pixel)
        Commander.attackMove(unit)
        unit.unready

        true
    }
  }

  private def pickSpot(unit: FriendlyUnitInfo): Option[(Pixel, String)] = {
    val mates = unit.squad.map(_.units.filter(u => u.alive && u.unitClass.isWarrior)).getOrElse(Seq(unit))
    val ids = mates.map(_.id).toSeq
    if (ids.isEmpty) return None

    val blocked: Set[(Int, Int)] = tabuTiles.get(unit.id)
      .filter { case (_, expiry) => tabuBlocks(expiry, With.frame) }.map(_._1).toSet

    // Last-known spots by recency (ever-seen enemies, alive or dead -
    // a death site may still harbor the last enemy), reachable and
    // unchecked only; halves of the pack take the two ranked spots.
    val spots = enemySpots()
    val ranked = SearchSpots.rank(spots, seenByUs(spots), With.frame)
    val reachableRanked = SearchSpots.tabu(reachable(unit, ranked), blocked)
    val assigned = SearchSpots.assign(ids, reachableRanked)
    assigned.get(unit.id).map { case (tx, ty) => (Tile(tx, ty).center, "foe") }
      .orElse(roamSpot(unit, ids, blocked))
  }

  /** Last-known enemy tiles, alive or dead, with their seen frames. */
  private def enemySpots(): Seq[(Int, Int, Int)] =
    With.units.everEnemy.toSeq.flatMap(e =>
      if (e.isWorker) None
      else Some((e.tile.x, e.tile.y, e.lastSeen)))

  /** Our last vision frame per spot tile (checked = covered after). */
  private def seenByUs(spots: Seq[(Int, Int, Int)]): Map[(Int, Int), Int] =
    spots.map { case (tx, ty, _) => (tx, ty) -> Tile(tx, ty).lastSeen }.toMap

  /** Spots a ground hull can walk to (fliers check everything). */
  private def reachable(unit: FriendlyUnitInfo, ranked: Seq[(Int, Int)]): Seq[(Int, Int)] =
    if (unit.flying) ranked
    else ranked.filter { case (tx, ty) =>
      walkdownReachable(isFlying = false, reachableRegion =
        With.paths.broodWarGroundDistance.reachable(unit.pixel, Tile(tx, ty).center))
    }

  private val roamRng = new scala.util.Random()

  /** Roam fallback: sample random walkable tiles, walk the sweep
    * order (unexplored roads first), halves split as in rank. */
  private def roamSpot(unit: FriendlyUnitInfo, ids: Seq[Int], blocked: Set[(Int, Int)]): Option[(Pixel, String)] = {
    val sampled = sampleRoamTiles(roamSamples).filterNot(t => blocked.contains((t.x, t.y)))
    val spots = sampled.map(t => SearchSpots.SweepSpot(
      t.x,
      t.y,
      t.explored,
      unit.pixelDistanceCenter(t.center) / 32.0,
      walkdownReachable(unit.flying,
        With.paths.broodWarGroundDistance.reachable(unit.pixel, t.center))))
    val ordered = SearchSpots.sweep(spots, SearchSpots.sweepDistantTiles)
    val pool = SearchSpots.assign(ids, ordered.map(s => (s.x, s.y)))
    val candidates = SearchSpots.preference(pool.get(unit.id), ordered.map(s => (s.x, s.y)))
    candidates.headOption.map { case (x, y) => (Tile(x, y).center, "roam") }
      .orElse(nearestRoadTile(unit, blocked))
  }

  /** Random walkable tiles across the map, one pick's worth. */
  private def sampleRoamTiles(count: Int): Seq[Tile] = {
    val w = With.mapTileWidth
    val h = With.mapTileHeight
    (0 until count).view
      .map(_ => Tile(roamRng.nextInt(w), roamRng.nextInt(h)))
      .filter(t => t.valid && t.walkable).toSeq
  }

  /** Last-resort road: nearest sampled-free walkable tile a land
    * road reaches - the sweep never stands on an empty pool while
    * reachable ground exists. */
  private def nearestRoadTile(unit: FriendlyUnitInfo, blocked: Set[(Int, Int)]): Option[(Pixel, String)] = {
    if ( ! unit.flying) {
      val tiles = (0 until With.mapTileWidth by 4).view
        .flatMap(x => (0 until With.mapTileHeight by 4).map(y => Tile(x, y)))
        .filter(t => t.walkable && ! blocked.contains((t.x, t.y))
          && With.paths.broodWarGroundDistance.reachable(unit.pixel, t.center))
      Maff.minBy(tiles)(t => unit.pixelDistanceCenter(t.center)).map(t => (t.center, "roam"))
    } else {
      val tiles = (0 until With.mapTileWidth by 4).view
        .flatMap(x => (0 until With.mapTileHeight by 4).map(y => Tile(x, y)))
        .filter(t => t.walkable && ! blocked.contains((t.x, t.y)))
      Maff.minBy(tiles)(t => unit.pixelDistanceCenter(t.center)).map(t => (t.center, "roam"))
    }
  }
}
