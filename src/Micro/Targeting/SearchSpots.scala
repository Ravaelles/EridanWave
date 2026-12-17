package Micro.Targeting

import Mathematics.Maff

/**
 * Mop-up search (pure tiles for the suite): when no fresh enemy is
 * tracked anywhere, the line stops standing and goes looking - two
 * last-known spots, halves of the pack each. Spots come from ever-seen
 * enemies (alive or dead - a death site may still harbor the pack);
 * a spot counts as checked once our own vision covered it after the
 * enemy was last seen there, so checked ghosts are never re-walked
 * while fresh trails re-arm themselves. Roam samples use the same
 * pick over grid staleness when no enemy spot is left.
 */
object SearchSpots {

  /** Cluster radius, in tiles: last-seen spots inside this merge - one screen is one check. */
  val clusterTiles: Double = 12.0

  /** Recheck horizon, in frames: our vision here this recent means
    * checked. Matches the three-minute memory horizon, so checks and
    * memories expire together and the patrol never stands still. */
  val recheckFrames: Int = 4320

  /**
   * Ranked distinct spots (pure tiles for the suite): most recent
   * enemy sighting first, clustered so nearby sightings collapse to
   * one check, unchecked only (our look predates the enemy sighting -
   * a fresh look means verified empty). Limit two: halves of the pack.
   */
  def rank(
    spots: Seq[(Int, Int, Int)],
    seenByUs: Map[(Int, Int), Int],
    nowFrame: Int,
    limit: Int = 2): Seq[(Int, Int)] = {
    val ordered = spots.sortBy(-_._3)
    val accepted = new scala.collection.mutable.ArrayBuffer[(Int, Int, Int)]()
    for (s <- ordered if accepted.size < limit) {
      val dominated = accepted.exists(a =>
        math.hypot(a._1 - s._1, a._2 - s._2) <= clusterTiles)
      val checked = seenByUs.get((s._1, s._2)).exists(ourFrame => ourFrame >= s._3)
      if ( ! dominated && ! checked) accepted += s
    }

    accepted.map(s => (s._1, s._2)).toSeq
  }

  /**
   * Halves by id (pure ints for the suite): sorted unit ids split at
   * the middle, first half to the first spot. One spot takes the whole
   * pack; no spots leaves every hull unassigned (roam below decides).
   */
  def assign(unitIds: Seq[Int], spots: Seq[(Int, Int)]): Map[Int, (Int, Int)] = {
    // Materialize first (owner order, BetaStar high-priority): callers
    // pass filtered views whose size misreports the surviving count,
    // so the size checks and indexing below threw on ladders the
    // mop-up now roams - same spots, counted honestly.
    val spotsV = spots.toVector
    if (spotsV.isEmpty || unitIds.isEmpty) return Map.empty
    if (spotsV.size == 1) return unitIds.map(_ -> spotsV.head).toMap

    val sorted = unitIds.sorted
    val half = sorted.size / 2
    sorted.zipWithIndex.map { case (id, i) => id -> spotsV(if (i < half) 0 else 1) }.toMap
  }

  /**
   * Stalest tiles first (pure tiles for the suite): the roam fallback
   * when no enemy spot is left - least-recently-seen walkable ground,
   * clustered so the halves sweep different corners instead of the
   * same one. Same pick shape as rank, over grid staleness.
   */
  def roam(
    staleTiles: Seq[(Int, Int, Int)],
    limit: Int = 2): Seq[(Int, Int)] = {
    val ordered = staleTiles.sortBy(-_._3)
    val accepted = new scala.collection.mutable.ArrayBuffer[(Int, Int, Int)]()
    for (s <- ordered if accepted.size < limit) {
      val dominated = accepted.exists(a =>
        math.hypot(a._1 - s._1, a._2 - s._2) <= clusterTiles)
      if ( ! dominated) accepted += s
    }

    accepted.map(s => (s._1, s._2)).toSeq
  }

  /**
   * Roam preference (pure tiles for the suite): the assigned half-spot
   * first, then the rest of the ranked roam in order - a hull whose
   * half is unreachable on the live pathfinder converges on its mate's
   * half instead of marching at a wall. The live gate beside the
   * caller walks this order and takes the first spot the game's own
   * pathfinder reaches, so the pack sweeps together rather than one
   * hull hanging while the other clears.
   */
  def preference(assigned: Option[(Int, Int)], ranked: Seq[(Int, Int)]): Seq[(Int, Int)] = {
    val head = assigned.toSeq
    head ++ ranked.filterNot(head.contains)
  }

  /**
   * Scout tile reachability (pure flags for the suite, mirrors the
   * walk-down gate beside it): fliers check everything, ground hulls
   * only scout tiles a land road reaches - an unscouted tile across a
   * cliff is not a destination, it is a wall to hang on.
   */
  def scoutTileReachable(isFlying: Boolean, pathExists: Boolean): Boolean =
    isFlying || pathExists

  /**
   * Checked-spot tabu (pure tiles for the suite): tiles the pack
   * already walked down and found empty stay out of the rank and the
   * roam until the window lapses - arrival must mean progress, never
   * a re-latch of the same stalest spot until the clock runs out.
   */
  def tabu(spots: Seq[(Int, Int)], blocked: Set[(Int, Int)]): Seq[(Int, Int)] =
    if (blocked.isEmpty) spots else spots.filterNot(blocked.contains)

  /** Second-pass sweep distance, in tiles (owner order, Drag_v_LingsUpg
    * endgame): with no unexplored road left, the roam commits this far
    * out instead of re-milling the same ground. */
  val sweepDistantTiles: Double = 60.0

  /** Sampled sweep candidate (pure tiles for the suite): tile, whether
    * our vision already covered it, how far it stands from the hull and
    * whether a road reaches it. The seam fills it; the table below only
    * reads it, so the engine can prove the wiring on pilot-owned flags.
    */
  case class SweepSpot(x: Int, y: Int, explored: Boolean, distTiles: Double, reachable: Boolean)

  /**
   * Sweep order (pure tiles for the suite, owner order Drag_v_LingsUpg
   * endgame): the first reachable unexplored tile wins - unseen ground
   * first, always. Second pass walks reachable ground sixty-plus tiles
   * out instead of re-milling the same ground while real trails wait
   * across the map. Reachable explored ground inside sixty is the last
   * resort, never nothing while a road exists.
   */
  def sweep(spots: Seq[SweepSpot], distantTiles: Double): Seq[SweepSpot] = {
    val open = spots.filter(_.reachable)
    val fresh = open.filterNot(_.explored)
    if (fresh.nonEmpty) fresh
    else {
      val far = open.filter(_.distTiles >= distantTiles)
      if (far.nonEmpty) far else open
    }
  }

  /** Free-region fallback (pure tiles for the suite): someone else's
    * ground, never ours and never the hull's own - a free (neutral)
    * region first, any other region if none is free, the nearer heart
    * breaking ties. */
  case class RegionHeart(x: Double, y: Double, isOurs: Boolean, isMine: Boolean, isFree: Boolean)

  def regionFallback(zones: Seq[RegionHeart], fromX: Double, fromY: Double): Option[(Double, Double)] = {
    val elsewhere = zones.filter(z => ! z.isOurs && ! z.isMine)
    val pool = elsewhere.filter(_.isFree) match {
      case free if free.nonEmpty => free
      case _                     => elsewhere
    }
    Maff.minBy(pool)(z => {
      val dx = z.x - fromX
      val dy = z.y - fromY
      dx * dx + dy * dy
    }).map(z => (z.x, z.y))
  }

  /** Busted-spot radius, in tiles (owner order 2026-12-09, Upg
    * stare-down): a destination we already see with no enemy left
    * within ten is checked-empty, however the memory reads - ten, so
    * an arrived pack never stands on a ghost pixel while real trails
    * wait elsewhere. */
  val bustTiles: Double = 10.0

  /**
   * Busted spot (pure flags for the suite): the tile is under live
   * vision right now and nothing with hit points stands within five -
   * the brown-background memory is wrong, release the latch and pick
   * a new target instead of standing around staring at it.
   */
  def spotBusted(tileVisibleNow: Boolean, enemiesNear: Int): Boolean =
    tileVisibleNow && enemiesNear == 0
}
