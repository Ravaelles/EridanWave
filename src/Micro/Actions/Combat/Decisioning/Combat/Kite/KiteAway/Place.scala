package Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway

import Lifecycle.{PerGame, With}
import Mathematics.{Maff, Points}
import Mathematics.Points.Pixel
import _root_.Micro.Actions.Combat.Maneuvering.IsReasonablePositionToRun
import _root_.Micro.Actions.Combat.Decisioning.Kiting.{DragoonDuel, KiteEscape, KiteProfile, KiteProfiles}
import Micro.Agency.OrderContinue
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Kite destination (owner order, one question per unit): where the
 * withdrawing hull steps - the cruise, the slide, the scan and the
 * held course all read the same nets and corners, so no leg walks the
 * duel into a pocket only the post-fix can push out of. Pure picking
 * over explicit reads; the legs own the orders. Held headings live
 * here beside the course they steady, reset per game with the rest.
 */
object Place extends PerGame {

  /** Shared mineral net, in tiles: stride plus the widest ring - one
    * net per frame for the cruise, the slide and the held course
    * alike, so no candidate reads a different field than the others. */
  val resourceNetTiles: Int = 17

  /** Held kite headings by unit: re-deriving every frame turns forever. */
  private val steadyHeadings = new scala.collection.mutable.HashMap[Int, (Double, Int)]()

  /** Held kite destinations by unit (owner order, 1v1 legs): the
    * heading hold drops where its ray reads a leg, and the fresh pick
    * then alternates left/right around it when the chaser runs
    * head-on - every switch eats a swing. The held spot stands while
    * it stays a legal escape on the fresh gates and inside the cone,
    * so the hull commits to one side of the leg instead of voting
    * again every frame. */
  private val heldSpots = new scala.collection.mutable.HashMap[Int, (Pixel, Int)]()

  /** Boxed hulls by unit (owner order, DragZeal pocket): the fan found
    * nothing to step to last frame, so the hull stood. The margin and
    * crowd latches read this instead of re-deriving the fan - one
    * writer per frame, reset per game with the rest. Frame-stamped: a
    * stand older than last frame never pins the latches open, so a
    * hull that stops kiting cannot hold yesterday's box forever. */
  private val boxedFrame = new scala.collection.mutable.HashMap[Int, Int]()

  def boxed(unitId: Int): Boolean = boxedFrame.get(unitId) match {
    case Some(f) if f == With.frame || f == With.frame - 1 => true
    case Some(_) => boxedFrame.remove(unitId); false
    case None => false
  }

  override def reset(): Unit = { steadyHeadings.clear(); heldSpots.clear(); boxedFrame.clear(); kiteGoals.clear() }

  /**
   * Kite-goal latch (owner order, 2Drag_v_3Zeal): the hull commits to
   * its escape destination instead of re-picking every frame - a goal
   * holds while the hull still walks it (over two tiles away), and at
   * most seven frames inside the deadband. Re-picks come only from a
   * fresh press, never from jitter. Per-unit state, reset per game.
   */
  private val kiteGoals = new scala.collection.mutable.HashMap[Int, (Pixel, Int)]()

  def holdsKiteGoal(unitId: Int, goal: Pixel, frame: Int): Boolean =
    kiteGoals.get(unitId).exists { case (g, f) => g == goal && frame - f < KiteEscape.kiteGoalFrames }

  /**
   * Committed stride (owner order): run twelve tiles straight or
   * subtly near it - square spins lose the loop. The straight cruise
   * first, then subtle turns alternating to the foe-far side; only a
   * fully blocked fan falls through to the square slide and the ring
   * scan below. Blocked means no road for four tiles fleeing exactly
   * away (owner rule) - the stride stays, the clearance bar stays
   * four. Subtle turns stay inside the continuation cone, so the old
   * order keeps cruising instead of resetting acceleration every
   * frame.
   */
  def committed(
    unit: FriendlyUnitInfo,
    dragoon: DragoonDuel,
    profile: KiteProfile,
    hasMeleeNearby: Boolean,
    fleeFirst: Boolean,
    nearDeadFar: Boolean,
    gunsNear: Boolean,
    leashedAway: Pixel,
    escapeStridePx: Double,
    mineralsNear: Seq[Pixel],
    geysersNear: Seq[Pixel]): Pixel = {
    if ( ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar) {
      val foe = unit.matchups.targetNearest.get
      val foePx = foe.pixel
      val base = unit.pixel.radiansTo(leashedAway)
      val square = unit.pixel.radiateRadians(base + KiteEscape.wallSlideRadians, dragoon.packBandTiles * 32.0)
      val squareOther = unit.pixel.radiateRadians(base - KiteEscape.wallSlideRadians, dragoon.packBandTiles * 32.0)
      val preferLeft = square.pixelDistance(foePx) >= squareOther.pixelDistance(foePx)
      // Approach ladder (owner order, 1DragWounded): one approach
      // only - forward rays of different lengths from the away
      // heading, longest first; then the ground-road sweep. No
      // square slides, no compass fan, no 1-tile steps into contact:
      // the only choice is how far forward, never which way. Every
      // tier keeps the flee direction (or already stands six-plus
      // tiles off); the box and the wall-slide own the genuinely
      // empty board instead of pulling the hull back in.
      val strides = KiteEscape.forwardStrides.map(_ * 32.0)
      val picked = strides.view.flatMap(stridePx => pickAt(unit, dragoon, foe, foePx, base, leashedAway, stridePx, mineralsNear, geysersNear, preferLeft)).headOption
        .orElse({
          val sweep = KiteEscape.sweepFarthest(unit.pixel, foePx, strides.last, _.walkable, mineralsNear, geysersNear,
            (a, b) => With.paths.groundPixels(a, b))
            .filter(p => reachable(unit, p) && reasonableRun(unit, p, foePx) && corridorClear(unit, p, mineralsNear, geysersNear) && edgeClear(p) &&
              KiteEscape.holdsFleeDirection(unit.pixel.pixelDistance(foePx), p.pixelDistance(foePx), KiteEscape.retreatBerthTiles * 32.0))
          if (sweep.isDefined) Debugging.Probe.note("KiteGate", unit.id, "sweep farthest road")
          sweep
        })
      if (picked.isDefined) Debugging.Probe.note("KiteGate", unit.id, s"placed stride=${(unit.pixelDistanceCenter(picked.get) / 32.0).toInt}")
      // Kite-goal latch (owner order, 2Drag_v_3Zeal): a fresh pick over
      // two tiles out re-arms the latch; inside the deadband the held
      // goal rides at most seven frames, then the hull re-picks instead
      // of milling while the presser closes. A pick nearer-far through
      // jitter never re-arms it - the walk holds its target.
      picked.foreach(p =>
        if (unit.pixelDistanceCenter(p) * Maff.inv32 > KiteEscape.kiteGoalTiles)
          kiteGoals(unit.id) = (p, With.frame))
      val stepped = picked.filter(p =>
        unit.pixelDistanceCenter(p) * Maff.inv32 > KiteEscape.kiteGoalTiles ||
        holdsKiteGoal(unit.id, p, With.frame)).orElse(
        kiteGoals.get(unit.id).filter { case (g, f) =>
          With.frame - f < KiteEscape.kiteGoalFrames &&
          reachable(unit, g) && KiteEscape.fleesAway(unit.pixel, g, foePx)
        }.map(_._1))
      // Boxed (owner order, DragZeal pocket): no stride, no valve and
      // no 1-tile step either - the hull stands where it is. The
      // margin and crowd latches read this next frame and release, so
      // the stand spends loaded volleys instead of posing for free
      // swings (a boxed hull shoots or dies either way).
      if (stepped.isEmpty) { boxedFrame(unit.id) = With.frame; Debugging.Probe.note("KiteGate", unit.id, "boxed stand") }
      else boxedFrame.remove(unit.id)
      stepped.getOrElse(fallbackSpot(unit, wallSlide(unit, foe, leashedAway, escapeStridePx)))
    } else { boxedFrame.remove(unit.id); leashedAway }
  }

  /**
   * Run-spot verdict (owner order, Drag_v_Zeal): every cruise, slide,
   * scan and valve candidate reads the one flee verdict - walkable,
   * off the walls, off the resources, off the cluster middles, with
   * somewhere to walk onward. The net is local to the candidate (like
   * the old mineral ban); middles ride the per-game cache.
   */
  def reasonableRun(unit: FriendlyUnitInfo, p: Points.Pixel, foePx: Points.Pixel): Boolean = {
    val (minerals, geysers) = IsReasonablePositionToRun.netsAround(p.tile, IsReasonablePositionToRun.lookupRadiusTiles)

    IsReasonablePositionToRun.check(
      p,
      foePx,
      _.walkable,
      minerals,
      geysers,
      IsReasonablePositionToRun.clusterMedoids)
  }

  /**
   * One ladder rung (pure pick over the same gates): the straight
   * cruise first, then the square slide, then the ring scan - the
   * smoothest move owns the frame, whatever the stride. Returns None
   * when the whole fan is unwalkable, pocketed or foe-bound, so the
   * ladder below can shorten the stride instead of standing.
   */
  private def pickAt(
    unit: FriendlyUnitInfo,
    dragoon: DragoonDuel,
    foe: UnitInfo,
    foePx: Pixel,
    base: Double,
    leashedAway: Pixel,
    stridePx: Double,
    mineralsNear: Seq[Pixel],
    geysersNear: Seq[Pixel],
    preferLeft: Boolean): Option[Pixel] = {
    // Nearest-to-previous (owner order, DragZeal legs): the fan commits
    // to the target it has instead of re-deriving the side every frame
    // from a jittering chaser - every clear turn of the tier ranks by
    // ground distance to the last ordered destination, and the nearest
    // valid step wins (same gates as ever). No memory yet: the old
    // first-clear ladder decides exactly as before.
    heldSpots.get(unit.id).map(_._1) match {
      case Some(prev) =>
        val clear = KiteEscape.escapeTurnLadder(preferLeft).view.map(t =>
          unit.pixel.radiateRadians(base + t, stridePx).walkablePixel).filter(p =>
          reachable(unit, p) && reasonableRun(unit, p, foePx) && corridorClear(unit, p, mineralsNear, geysersNear) && edgeClear(p) &&
            KiteEscape.rayClear(unit.pixel, p, _.walkable, 4.0) && KiteEscape.fleesAway(unit.pixel, p, foePx))
          .map(p => (p, With.paths.groundPixels(p, prev))).toSeq
        KiteEscape.nearestToPrev(clear).orElse({
          // Same ranking as the cruise above: the slide and the scan
          // commit to the previous destination instead of flapping to
          // whichever validates first when the chaser runs head-on.
          val slide = wallSlide(unit, foe, leashedAway, stridePx)
          val slideOk = if (reachable(unit, slide) && reasonableRun(unit, slide, foePx) && corridorClear(unit, slide, mineralsNear, geysersNear) && edgeClear(slide) && KiteEscape.fleesAway(unit.pixel, slide, foePx)) Some((slide, With.paths.groundPixels(slide, prev))) else None
          val scanned = scanEscape(unit, foePx, stridePx).filter(p => reachable(unit, p) && reasonableRun(unit, p, foePx) && corridorClear(unit, p, mineralsNear, geysersNear)).map(p => (p, With.paths.groundPixels(p, prev))).toSeq
          KiteEscape.nearestToPrev(slideOk.toSeq ++ scanned)
        })
      case None =>
        KiteEscape.pickEscapeTurn(unit.pixel, base, stridePx, preferLeft, p =>
          reachable(unit, p) && reasonableRun(unit, p, foePx) && corridorClear(unit, p, mineralsNear, geysersNear) && edgeClear(p) && KiteEscape.rayClear(unit.pixel, p, _.walkable, 4.0))
          .map(t => unit.pixel.radiateRadians(base + t, stridePx).walkablePixel)
          .filter(p => reachable(unit, p) && reasonableRun(unit, p, foePx) && corridorClear(unit, p, mineralsNear, geysersNear) && edgeClear(p) && KiteEscape.fleesAway(unit.pixel, p, foePx))
          .orElse({
            val slide = wallSlide(unit, foe, leashedAway, stridePx)
            if (reachable(unit, slide) && reasonableRun(unit, slide, foePx) && corridorClear(unit, slide, mineralsNear, geysersNear) && edgeClear(slide) && KiteEscape.fleesAway(unit.pixel, slide, foePx)) Some(slide)
            else scanEscape(unit, foePx, stridePx).filter(p => reachable(unit, p) && reasonableRun(unit, p, foePx) && corridorClear(unit, p, mineralsNear, geysersNear))
          })
    }
  }

  /**
   * Last resort (owner order, Drag_v_Zeal): the whole fan found
   * nothing - step one tile straight off the nearest live melee
   * blade instead of freezing for the generic Attack to chase with.
   * Walkable and reachable, or nothing - a hung order is worse than
   * standing, and the stand below still owns the frame.
   */
  def lastResort(unit: FriendlyUnitInfo): Option[Pixel] = {
    val foe = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.alive && t.likelyStillThere && t.unitClass.melee))(unit.pixelDistanceEdge(_)).getOrElse(return None)
    val spot = KiteEscape.fleeMelee(unit.pixel, foe.pixel).walkablePixel
    // No wall-hug (owner order): the 1-tile step must stand clear of
    // walls like every tier above - hugging reads walkable but strands
    // the next fan. Cluster and onward checks stay out: a last resort
    // that demanded them would stand more often than it steps.
    if (spot.walkable && With.paths.groundPathExists(unit.tile, spot.tile) && IsReasonablePositionToRun.wallMarginClear(spot, _.walkable)) Some(spot)
    else None
  }

  /**
   * Crowd valve (owner order, Drag_v_Zeal mill): up to two nearest live
   * warrior foes inside six tiles, straight four tiles away from their
   * centroid. Walkable and reachable, or nothing - a hung order is
   * worse than standing. Must land farther from the pack than we
   * stand: fleeing into the foe is never an escape.
   */
  private def crowdValve(unit: FriendlyUnitInfo): Option[Pixel] = {
    val pack = unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && e.unitClass.isWarrior &&
        unit.pixelDistanceEdge(e) <= KiteEscape.crowdValveRadiusTiles * 32.0).toSeq
      .sortBy(unit.pixelDistanceEdge(_)).take(KiteEscape.crowdValveFoes)
    if (pack.isEmpty) return None

    val spot = KiteEscape.centroidAway(unit.pixel, pack.map(_.pixel), KiteEscape.crowdValveTiles * 32.0).walkablePixel
    val centroid = Pixel(pack.map(_.pixel.x).sum / pack.size, pack.map(_.pixel.y).sum / pack.size)
    if (spot.walkable && With.paths.groundPathExists(unit.tile, spot.tile) &&
      spot.pixelDistance(centroid) > unit.pixel.pixelDistance(centroid) && reasonableRun(unit, spot, centroid)) Some(spot)
    else None
  }

  /**
   * Steady the course: re-deriving the heading every frame from a
   * jittering chaser turns forever instead of cruising, so a held
   * heading stands until it lapses or the duel turns past the cone.
   * Lone blades only: the mirror stays twitchy on purpose. New games
   * restart the frame counter, which releases every hold.
   */
  def steadied(
    unit: FriendlyUnitInfo,
    dragoon: DragoonDuel,
    committed: Pixel,
    hasMeleeNearby: Boolean,
    fleeFirst: Boolean,
    nearDeadFar: Boolean,
    gunsNear: Boolean,
    escapeStridePx: Double,
    mineralsNear: Seq[Pixel],
    geysersNear: Seq[Pixel]): Pixel = {
    val freshHeading = unit.pixel.radiansTo(committed)
    val foePxOpt = unit.matchups.targetNearest.map(_.pixel)
    steadyHeadings.get(unit.id) match {
      case Some((held, heldFrame)) if ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar &&
        ! dragoon.shouldRefreshHeading(heldFrame, With.frame) &&
        KiteEscape.holdsHeading(freshHeading, held, OrderContinue.headingConeRadians) &&
        reachable(unit, unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel) &&
        reasonableRun(unit, unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel, foePxOpt.getOrElse(unit.pixel)) &&
        corridorClear(unit, unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel, mineralsNear, geysersNear) &&
        edgeClear(unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel) &&
        foePxOpt.forall(foePx => KiteEscape.fleesAway(unit.pixel, unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel, foePx)) =>
        unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel
      case _ =>
        if ( ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar) steadyHeadings(unit.id) = (freshHeading, With.frame)
        committed
    }
  }

  /**
   * Held destination (owner order, 1v1 legs): the heading hold above
   * drops where its ray reads a leg, and the fresh pick then
   * alternates left/right around it when the chaser runs head-on -
   * every switch eats a swing. The held spot stands while it stays a
   * legal escape on the fresh gates and the fresh pick still walks
   * near it (same cone as the heading hold), so the hull commits to
   * one side of the leg instead of voting again every frame. Lapses
   * with the heading hold; arriving re-picks (a stood-on point is no
   * destination); the duel turning past the cone re-picks.
   */
  def heldSpot(
    unit: FriendlyUnitInfo,
    dragoon: DragoonDuel,
    steadied: Pixel,
    hasMeleeNearby: Boolean,
    fleeFirst: Boolean,
    nearDeadFar: Boolean,
    gunsNear: Boolean,
    mineralsNear: Seq[Pixel],
    geysersNear: Seq[Pixel]): Pixel = {
    val foePxOpt = unit.matchups.targetNearest.map(_.pixel)
    heldSpots.get(unit.id) match {
      case Some((held, heldFrame)) if ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar &&
        ! dragoon.shouldRefreshHeading(heldFrame, With.frame) &&
        reachable(unit, held) &&
        reasonableRun(unit, held, foePxOpt.getOrElse(unit.pixel)) &&
        corridorClear(unit, held, mineralsNear, geysersNear) &&
        edgeClear(held) &&
        foePxOpt.forall(foePx => KiteEscape.fleesAway(unit.pixel, held, foePx)) &&
        KiteEscape.holdsSpot(held, unit.pixel, steadied, OrderContinue.headingConeRadians) =>
        Debugging.Probe.note("KiteGate", unit.id, "holds spot")
        held
      case _ =>
        if ( ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar) heldSpots(unit.id) = (steadied, With.frame)
        steadied
    }
  }

  /**
   * Reachability read (g3 silent death f159-195: no orders for 36f on a
   * walkable-but-unreachable point - walkablePixel clamps across wall
   * corners, the order hangs and the hull never goes ready again).
   * Ground path from the hull, not just the tile flag; the scan and
   * slide below ride the same read through their walkable closures.
   */
  def reachable(unit: FriendlyUnitInfo, p: Points.Pixel): Boolean =
    p.walkable && With.paths.groundPathExists(unit.tile, p.tile)

  /**
   * Resource corridor (owner order, 1Drag_v_4Zeal): a clear spot past
   * a mineral line still walks the hull through the field - the ban
   * covers the whole ray, not just the endpoint, on the cruise, the
   * slide and the held course alike. One net per frame (stride plus
   * the widest ring), shared by every candidate below.
   */
  def corridorClear(unit: FriendlyUnitInfo, to: Points.Pixel, mineralsNear: Seq[Pixel], geysersNear: Seq[Pixel]): Boolean =
    KiteEscape.corridorClear(unit.pixel, to, mineralsNear, geysersNear)

  def edgeClear(p: Points.Pixel): Boolean =
    KiteEscape.clearOfEdge(p.tile.x, p.tile.y, With.mapTileWidth, With.mapTileHeight)

  /**
   * Resource net (thin game read): minerals and geysers inside radius
   * tiles of the hull - one shared lookup for the corridor and the
   * backstop instead of a net per candidate.
   */
  def resourceNet(unit: FriendlyUnitInfo, tiles: Int): (Seq[Pixel], Seq[Pixel]) =
    IsReasonablePositionToRun.netsAround(unit.tile, tiles)

  /**
   * Mineral ban (thin game reads over the pure rings, owner order,
   * 1Drag_v_4Zeal): escape candidates keep off minerals and geysers -
   * the cruise, the slide and the scan read the same net, so no leg
   * walks the duel into a mineral pocket only the post-fix can push
   * out of. Stricter than the asked 1.9 tiles (the rings hold 2.1 and
   * 3.6), so the ban below always satisfies the bar above it.
   */
  def clearOfMinerals(p: Points.Pixel): Boolean = {
    val (minerals, geysers) = IsReasonablePositionToRun.netsAround(p.tile, IsReasonablePositionToRun.lookupRadiusTiles)
    IsReasonablePositionToRun.clearOfResources(p, minerals, geysers)
  }

  /**
   * Resource-clear flee spot (owner order): large hulls wedge between
   * fields and die there, so a flee point inside the knob rings slides
   * onto the ring along the away-ray - the duel's direction survives,
   * only the distance grows. The wide geyser ring strides past it to
   * the far side instead of hugging it. The net covers the widest ring
   * (tilesInRadius, never adjacent9 - a narrow net starves the veto).
   * Deterministic per frame (a settled spot projects onto itself), so
   * the dedup holds the order instead of flapping.
   */
  def clearFleeSpot(unit: FriendlyUnitInfo, spot: Pixel): Pixel = {
    if ( ! IsReasonablePositionToRun.applies(unit.unitClass.size == ProxyBwapi.Size.Large, unit.flying)) return spot

    val nearby = spot.tile.tilesInRadius(IsReasonablePositionToRun.lookupRadiusTiles).view.flatMap(_.units).toSeq
    val minerals = nearby.filter(_.unitClass.isMinerals).map(_.pixel)
    val geysers = nearby.filter(_.unitClass.isGas).map(_.pixel)
    if (IsReasonablePositionToRun.clearOfResources(spot, minerals, geysers)) return spot

    IsReasonablePositionToRun.pushClear(spot, minerals, geysers).walkablePixel
  }

  /**
   * Pack leash (owner order): a kiter that ran more than six tiles from
   * its nearest friendly warrior steers back toward the pack instead of
   * across the map - but never closer to the chaser than it stands, and
   * never on a heading that turns it back into the chase. No warriors
   * out, no leash: a lone hull kites free. Near-dead hulls keep their
   * far flight instead of dying among friends. The return lands on the
   * six-tile ring, never at the friend's feet: the yield keeps its
   * distance while the pack stays in sharing range.
   */
  def leashed(unit: FriendlyUnitInfo, foe: UnitInfo, away: Points.Pixel, profile: KiteProfile): Points.Pixel = {
    val dragoon = KiteProfiles.asDragoon(profile)
    if (dragoon.isNearDead(unit.shieldPoints, unit.unitClass.maxShields)) return away

    val mates = unit.matchups.allies.view.filter(a =>
      a.alive && a.id != unit.id && a.unitClass.isWarrior).toVector
    // Duo cohesion (owner order, 2Drag_v_3Zeal): exactly one live mate
    // left and past the band means the duo is splitting into solo
    // duels - the flee point drifts back toward it instead of across
    // the map. Never closer to the chaser than the flee point stands:
    // a pull into the press donates both hulls. Falls through to the
    // leash below when the mate is close or the pull walks into guns.
    if (mates.size == 1) {
      val mate = mates.head
      if (KiteEscape.shouldCohere(mates.size, unit.pixelDistanceEdge(mate) * Maff.inv32, dragoon.packBandTiles)) {
        val over = mate.pixel.pixelDistance(away) - dragoon.packBandTiles * 32.0
        if (over > 0) {
          val pulled = away.project(mate.pixel, over).walkablePixel
          if (foe.pixelDistanceEdge(pulled) >= foe.pixelDistanceEdge(away)) return pulled
        } else return away
      }
    }

    Maff.minBy(unit.matchups.allies.view.filter(a =>
      a.alive && a.id != unit.id && a.unitClass.isWarrior))(unit.pixelDistanceEdge(_))
      .filter(f => KiteEscape.shouldLeash(
        unit.pixelDistanceEdge(f) * Maff.inv32,
        dragoon.packBandTiles,
        f.pixelDistanceEdge(foe),
        unit.pixelDistanceEdge(foe),
        KiteEscape.alignedAway(unit.pixel, f.pixel, foe.pixel)))
      .map(f => {
        val over = f.pixel.pixelDistance(away) - dragoon.packBandTiles * 32.0
        if (over <= 0) away else away.project(f.pixel, over).walkablePixel
      })
      .getOrElse(away)
  }

  /**
   * Wall slide seam (thin game reads over the pure pick kernel): the
   * cruise ray hit something unwalkable inside the stride, so slide
   * square along it instead. Both slide rays are probed walkable,
   * runway-clear and reachable, and the foe-far side wins; boxed-in
   * falls back to the clamped point - pressing a wall we cannot leave
   * still beats standing in the open. Slide rays need runway too:
   * turning along a wall that pockets two tiles on just trades one
   * trap for another. Reachability matters: walkablePixel clamps
   * across wall corners, and an unreachable goal hangs the order.
   */
  def wallSlide(unit: FriendlyUnitInfo, foe: UnitInfo, away: Points.Pixel, stridePx: Double): Points.Pixel = {
    val base = unit.pixel.radiansTo(away)
    val leftPt = unit.pixel.radiateRadians(base + KiteEscape.wallSlideRadians, stridePx)
    val rightPt = unit.pixel.radiateRadians(base - KiteEscape.wallSlideRadians, stridePx)
    val (minerals, geysers) = resourceNet(unit, tiles = resourceNetTiles)
    def rayOk(pt: Points.Pixel): Boolean =
      pt.walkable && hasRunway(unit.pixel, pt) && With.paths.groundPathExists(unit.tile, pt.tile) && reasonableRun(unit, pt, foe.pixel) &&
        KiteEscape.corridorClear(unit.pixel, pt, minerals, geysers) &&
        KiteEscape.clearOfEdge(pt.tile.x, pt.tile.y, With.mapTileWidth, With.mapTileHeight)
    KiteEscape.pickWallSlide(
      leftBlocked = ! rayOk(leftPt),
      rightBlocked = ! rayOk(rightPt),
      leftFarther = leftPt.pixelDistance(foe.pixel) >= rightPt.pixelDistance(foe.pixel))
      .map(turn => unit.pixel.radiateRadians(base + turn, stridePx).walkablePixel)
      .getOrElse(fallbackSpot(unit, away))
  }

  /**
   * Fallback spot (thin game reads): the clamped point when every ray
   * fails - but never an unreachable one. A walkable-but-unreachable
   * goal hangs the order (g3 silence f159-195); standing beats a hung
   * order, the next frame re-votes anyway.
   */
  def fallbackSpot(unit: FriendlyUnitInfo, spot: Points.Pixel): Points.Pixel = {
    val w = spot.walkablePixel
    if (w.walkable && With.paths.groundPathExists(unit.tile, w.tile) && clearOfMinerals(w)) w else unit.pixel
  }

  /**
   * Runway seam (thin game read over the pure kernel): slide and scan
   * rays count only with the far horizon clear - the kernel checks ten
   * tiles past the point, so a perpendicular wall or a tree line
   * anywhere on a candidate ray fails it instead of pocketing it.
   */
  def hasRunway(from: Points.Pixel, to: Points.Pixel): Boolean =
    KiteEscape.hasRunway(from, to, _.walkable)

  /**
   * Escape scan seam (thin game reads over the pure kernel): the
   * straight cruise walks into the mouth and both square turns fail it
   * too, so sample the ring and take the walkable, runway-clear pixel
   * farthest from the chaser. Resource-adjacent rays never win (owner
   * order, 1Drag_v_4Zeal): the same tilesInRadius net the final
   * clearance reads, so the ring chooses around the fields instead of
   * relying on the post-fix alone. Deterministic, so no in-place
   * hopping. Candidates need a ground path from the hull - walkable is
   * not reachable across wall corners. Boxed-in finds nothing and the
   * press holds the slide point.
   */
  def scanEscape(unit: FriendlyUnitInfo, foePx: Points.Pixel, stridePx: Double): Option[Points.Pixel] = {
    // The net covers the stride plus the widest ring: corridor samples
    // and dead-end rays read past the candidate, so a 5-tile net
    // around the hull would blind them to the far half of the ray.
    val nearby = unit.tile.tilesInRadius(IsReasonablePositionToRun.lookupRadiusTiles + (stridePx / 32).toInt).view.flatMap(_.units).toSeq
    // Eight-tile ground-road sweep (owner order, 1DragWounded): rank
    // by road from the foe, longest wins - the ring's air distance
    // lies across walls. Same road reader the held ranking uses.
    KiteEscape.scanEscape(unit.pixel, foePx, stridePx,
      t => t.walkable &&
        KiteEscape.clearOfEdge(t.x, t.y, With.mapTileWidth, With.mapTileHeight) &&
        With.paths.groundPathExists(unit.tile, t),
      nearby.filter(_.unitClass.isMinerals).map(_.pixel),
      nearby.filter(_.unitClass.isGas).map(_.pixel),
      (a, b) => With.paths.groundPixels(a, b))
  }
}
