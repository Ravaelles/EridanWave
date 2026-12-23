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
 * enemy position is known anywhere (no live-tracked non-worker
 * enemy), warriors stop standing in Fight with nobody to shoot
 * and go looking - last-known enemy spots first (halves of the
 * pack), reachable unexplored ground after that. Every ground
 * pick needs a region road (the same reachability Target's
 * ground-path gate reads); a spot the pack cannot actually walk
 * down releases on hold expiry and tabus, so the sweep moves on.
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

  /** Checked-spot tabu, in frames: a released spot stays out of
    * every pick for two hold windows, so release means progress. */
  val tabuFrames: Int = 960

  /** Sample count per roam pick: fifty random tiles per pick. */
  val roamSamples: Int = 50

  // Latched spots and checked tiles by unit (reset per game from
  // CherryVis.initialize, the diagnostics reset seam).
  private val searchSpots = mutable.HashMap[Int, (Pixel, Int)]()
  private val tabuTiles = mutable.HashMap[Int, mutable.HashMap[(Int, Int), Int]]()

  // Ranked spots memo: recomputed at most once per frame however
  // many hulls pick in the same agency cycle.
  private var rankedFrame: Int = Int.MinValue
  private var rankedCache: Seq[(Int, Int)] = Seq.empty

  def reset(): Unit = {
    searchSpots.clear()
    tabuTiles.clear()
    rankedFrame = Int.MinValue
    rankedCache = Seq.empty
  }

  /** Game seconds from a frame (24fps logic rate, pure for the suite). */
  def gameSecondsOf(frame: Int): Double = frame / 24.0

  /** The gate (pure flags for the suite): UMS only, mobile warriors
    * (reavers keep the pair doctrine), contact history exists (a
    * blind opening never roams), past the fifteen-second opening
    * grace, zero known enemies, and no transport boarding intent. */
  def shouldSearch(
    umsMode: Boolean,
    isWarrior: Boolean,
    isReaver: Boolean,
    canMove: Boolean,
    loaded: Boolean,
    hasHistory: Boolean,
    anyKnownEnemy: Boolean,
    gameSeconds: Double,
    toBoard: Boolean): Boolean =
    umsMode && isWarrior && ! isReaver && canMove && ! loaded && hasHistory && ! anyKnownEnemy && gameSeconds > minGameSeconds && ! toBoard

  /** Latch release (pure flags): arrival, a visibly empty spot, or
    * the hold outliving its window - never mere flicker. */
  def latchReleased(arrived: Boolean, busted: Boolean, heldFrames: Int): Boolean =
    arrived || busted || heldFrames > searchHoldFrames

  /** Tabu read (pure flags): an unexpired arrival blocks the tile. */
  def tabuBlocks(expiryFrame: Int, nowFrame: Int): Boolean =
    nowFrame < expiryFrame

  /** Spot reachability (pure flags): fliers check everything,
    * ground hulls need a land road (region reachability, by-name
    * so fliers never pay for the lookup). */
  def walkdownReachable(isFlying: Boolean, reachableRegion: => Boolean): Boolean =
    isFlying || reachableRegion

  /** Per-hull eligibility (the gate's unit-side terms, read once). */
  private def searchEligible(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && ! Protoss.Reaver(unit) && unit.canMove && ! unit.loaded

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.ready) return false

    if ( ! With.umsMode || ! searchEligible(unit)) return false

    // Latch maintenance runs before the gate reads: flicker cannot
    // erase a committed spot, and an arrival on the contact frame
    // still tabus its tile.
    maintainLatch(unit)

    val gate = shouldSearch(
      umsMode        = With.umsMode,
      isWarrior      = unit.unitClass.isWarrior,
      isReaver       = Protoss.Reaver(unit),
      canMove        = unit.canMove,
      loaded         = unit.loaded,
      hasHistory     = With.units.everEnemy.nonEmpty,
      anyKnownEnemy  = With.units.enemy.exists(e => e.alive && e.likelyStillThere && ! e.isWorker),
      gameSeconds    = gameSecondsOf(With.frame),
      toBoard        = unit.agent.toBoard.isDefined)
    if ( ! gate) return false

    val held = searchSpots.get(unit.id)
    val spot = held.map { case (pixel, _) => (pixel, "held") }.orElse(pickSpot(unit))
    spot match {
      case None =>
        searchSpots.remove(unit.id)

        false
      case Some((pixel, where)) =>
        if (held.isEmpty) searchSpots(unit.id) = (pixel, With.frame)
        if ((With.frame + unit.id) % 96 == 0)
          Probe.note("Search", unit.id, s"$where at=${pixel.x},${pixel.y}")
        unit.agent.act("Search")
        unit.agent.toAttack = None
        unit.agent.decision.set(pixel)
        Commander.attackMove(unit)

        true
    }
  }

  /** Release the latch on arrival, bust or hold expiry; every
    * release tabus the tile so the re-pick moves on. */
  private def maintainLatch(unit: FriendlyUnitInfo): Unit = {
    searchSpots.get(unit.id).foreach { case (pixel, frame) =>
      val arrived = unit.pixelDistanceCenter(pixel) <= searchArriveTiles * 32.0
      val busted = pixel.visible && With.units.enemy.count(e =>
        e.alive && e.totalHealth >= 1 && e.pixelDistanceCenter(pixel) <= SearchSpots.bustTiles * 32.0) == 0
      if (latchReleased(arrived = arrived, busted = busted, heldFrames = With.frame - frame)) {
        searchSpots.remove(unit.id)
        tabuAdd(unit.id, (pixel.tile.x, pixel.tile.y), With.frame + tabuFrames)
      }
    }
  }

  private def tabuAdd(unitId: Int, tile: (Int, Int), expiry: Int): Unit =
    tabuTiles.getOrElseUpdate(unitId, mutable.HashMap.empty)(tile) = expiry

  /** Unexpired tabu tiles across the pack (checked ground stays
    * out for every hull, not just the one that cleared it). */
  private def blockedFor(ids: Seq[Int]): Set[(Int, Int)] =
    ids.flatMap(id => tabuTiles.get(id)
      .map(_.filter { case (_, expiry) => tabuBlocks(expiry, With.frame) }.keys)
      .getOrElse(Set.empty[(Int, Int)])).toSet

  private def pickSpot(unit: FriendlyUnitInfo): Option[(Pixel, String)] = {
    val mates = unit.squad.map(_.units.filter(u => u.alive && searchEligible(u))).getOrElse(Seq(unit))
    val ids = mates.map(_.id).toSeq
    if (ids.isEmpty) return None

    val blocked: Set[(Int, Int)] = blockedFor(ids)

    // Last-known spots by recency, reachable and unchecked only;
    // halves of the pack take the two ranked spots.
    val reachableRanked = SearchSpots.tabu(reachable(unit, rankedSpots()), blocked)
    val assigned = SearchSpots.assign(ids, reachableRanked)
    assigned.get(unit.id).map { case (tx, ty) => (Tile(tx, ty).center, "foe") }
      .orElse(roamSpot(unit, ids, blocked))
  }

  /** Ranked last-known spots, memoized per frame (see fields). */
  private def rankedSpots(): Seq[(Int, Int)] = {
    if (rankedFrame != With.frame) {
      rankedFrame = With.frame
      val spots = enemySpots()
      rankedCache = SearchSpots.rank(spots, seenByUs(spots))
    }
    rankedCache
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
      With.paths.broodWarGroundDistance.reachable(unit.pixel, Tile(tx, ty).center)
    }

  /** Roam seed shared by the pack within one hold window: mates
    * sample the same tiles, so halves splitting is coordinated. */
  private def roamSeed(ids: Seq[Int]): Long =
    ids.foldLeft(0)((h, id) => h * 31 + id) ^ (With.frame / searchHoldFrames)

  /** Roam fallback: sample random tiles, walk the sweep order
    * (unexplored roads first), halves split as in rank. */
  private def roamSpot(unit: FriendlyUnitInfo, ids: Seq[Int], blocked: Set[(Int, Int)]): Option[(Pixel, String)] = {
    val rng = new scala.util.Random(roamSeed(ids))
    val sampled = sampleRoamTiles(roamSamples, rng, unit.flying).filterNot(t => blocked.contains((t.x, t.y)))
    val spots = sampled.map(t => SearchSpots.SweepSpot(
      t.x,
      t.y,
      t.explored,
      unit.pixelDistanceCenter(t.center) / 32.0,
      walkdownReachable(unit.flying,
        With.paths.broodWarGroundDistance.reachable(unit.pixel, t.center))))
    val orderedTiles = SearchSpots.sweep(spots, SearchSpots.sweepDistantTiles).map(s => (s.x, s.y))
    val pool = SearchSpots.assign(ids, orderedTiles)
    val candidates = SearchSpots.preference(pool.get(unit.id), orderedTiles)
    candidates.collectFirst { case (x, y) if walkdownReachable(unit.flying,
        With.paths.broodWarGroundDistance.reachable(unit.pixel, Tile(x, y).center)) =>
        (Tile(x, y).center, "roam") }
      .orElse(nearestRoadTile(unit, blocked))
  }

  /** Random tiles across the map, one pick's worth (fliers may
    * roam over unwalkable ground; ground hulls sample walkable). */
  private def sampleRoamTiles(count: Int, rng: scala.util.Random, flying: Boolean): Seq[Tile] = {
    val w = With.mapTileWidth
    val h = With.mapTileHeight
    (0 until count).view
      .map(_ => Tile(rng.nextInt(w), rng.nextInt(h)))
      .filter(t => t.valid && (flying || t.walkable)).toSeq
  }

  /** Last-resort road: nearest unblocked tile a road reaches - the
    * sweep never stands on an empty pool while ground exists. */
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
        .filter(t => ! blocked.contains((t.x, t.y)))
      Maff.minBy(tiles)(t => unit.pixelDistanceCenter(t.center)).map(t => (t.center, "roam"))
    }
  }
}
