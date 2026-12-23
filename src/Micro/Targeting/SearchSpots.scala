package Micro.Targeting

/**
 * Mop-up search spots (pure tiles for the suite; ported from
 * f/step-a, trimmed to the kernels UmsSearch uses): when no enemy
 * is known anywhere, the pack walks last-known spots instead of
 * standing - two spots, halves of the pack each. A spot counts as
 * checked once our own vision covered it after the enemy was last
 * seen there, so verified ghosts are never re-walked.
 */
object SearchSpots {

  /** Cluster radius, in tiles: last-seen spots inside this merge. */
  val clusterTiles: Double = 12.0

  /**
   * Ranked distinct spots (pure tiles): most recent enemy sighting
   * first, clustered, unchecked only. Limit two: halves of the pack.
   */
  def rank(
    spots: Seq[(Int, Int, Int)],
    seenByUs: Map[(Int, Int), Int],
    limit: Int = 2): Seq[(Int, Int)] = {
    val ordered = spots.sortBy(-_._3)
    val accepted = new scala.collection.mutable.ArrayBuffer[(Int, Int, Int)]()
    for (s <- ordered if accepted.size < limit) {
      val dominated = accepted.exists(a =>
        math.hypot(a._1 - s._1, a._2 - s._2) <= clusterTiles)
      // Strictly later: our frame at the sighting itself is the
      // sighting, not an empty check after it.
      val checked = seenByUs.get((s._1, s._2)).exists(ourFrame => ourFrame > s._3)
      if ( ! dominated && ! checked) accepted += s
    }

    accepted.map(s => (s._1, s._2)).toSeq
  }

  /**
   * Halves by id (pure ints): sorted unit ids split at the middle,
   * first half to the first spot. One spot takes the whole pack.
   */
  def assign(unitIds: Seq[Int], spots: Seq[(Int, Int)]): Map[Int, (Int, Int)] = {
    val spotsV = spots.toVector
    if (spotsV.isEmpty || unitIds.isEmpty) return Map.empty

    if (spotsV.size == 1) return unitIds.map(_ -> spotsV.head).toMap

    val sorted = unitIds.sorted
    val half = (sorted.size + 1) / 2
    sorted.zipWithIndex.map { case (id, i) => id -> spotsV(if (i < half) 0 else 1) }.toMap
  }

  /** Checked-spot tabu (pure tiles): arrived spots stay out of picks. */
  def tabu(spots: Seq[(Int, Int)], blocked: Set[(Int, Int)]): Seq[(Int, Int)] =
    if (blocked.isEmpty) spots else spots.filterNot(blocked.contains)

  /**
   * Roam preference (pure tiles): the assigned half-spot first, then
   * the rest of the ranked sweep in order - a hull whose half is
   * unreachable converges on its mate's instead of marching at a wall.
   */
  def preference(assigned: Option[(Int, Int)], ranked: Seq[(Int, Int)]): Seq[(Int, Int)] = {
    val head = assigned.toSeq
    head ++ ranked.filterNot(head.contains)
  }

  /** Second-pass sweep distance, in tiles: with no unexplored road
    * left, the roam commits this far out instead of re-milling. */
  val sweepDistantTiles: Double = 60.0

  /** Sampled sweep candidate (pure tiles): the seam fills it. */
  case class SweepSpot(x: Int, y: Int, explored: Boolean, distTiles: Double, reachable: Boolean)

  /**
   * Sweep order (pure tiles): first reachable unexplored tile wins;
   * second pass reachable ground sixty-plus tiles out; reachable
   * explored ground inside sixty is the last resort.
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

  /** Busted-spot radius, in tiles: a destination we already see
    * with no enemy left within ten is checked-empty. */
  val bustTiles: Double = 10.0

  /** Busted spot (pure flags): spot visible now, nothing hostile on it. */
  def spotBusted(tileVisibleNow: Boolean, enemiesNear: Int): Boolean =
    tileVisibleNow && enemiesNear == 0
}
