package Micro.Actions.Combat.Decisioning.Kiting

import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Combat.Maneuvering.IsReasonablePositionToRun

/**
 * Escape geometry (owner order): where the hull runs - yields, leashes,
 * headings, spots, slides, runways, scans, strides, valves, duel contact
 * ownership, blade holds. Pure geometry over walkability reads;
 * split from KiteEngine so the escape question has one home.
 */
object KiteEscape {
  def walkbackPixels(cooldownLeft: Int, topSpeedPixels: Double, latencyFrames: Int): Double =
    Math.max(0, cooldownLeft - (latencyFrames + 2)) * topSpeedPixels
  /** Contact floor: under blades the yield takes the paced step over the wound want, never below it. */
  def contactYield(woundWantPixels: Double, pacedPixels: Double): Double =
    Math.max(woundWantPixels, pacedPixels)
  /** Edge-capped yield: the step never walks past the gun's own reach minus the edge margin. */
  def edgeCappedYield(stepPixels: Double, distTiles: Double, rangeTiles: Double, edgeTiles: Double): Double =
    Math.min(stepPixels, Math.max(0.0, rangeTiles - edgeTiles - distTiles) * 32.0)
  /** Nearer-step abort (pure pixels for the suite): a kite step landing
   * closer to the foe than it starts is a mis-set - the leg stands down
   * instead of walking into contact. Equal holds (a zero step plants). */
  def abortsNearerStep(distDestPx: Double, distNowPx: Double): Boolean =
    distDestPx < distNowPx

  /** Foe-side clearance (owner order, 2Drag_v_3Zeal): a kite step
    * landing inside this of the foe is no escape - the hull arrives
    * into contact, re-picks every frame and never reaches top speed.
    */
  val foeClearTiles: Double = 3.5
  def clearsFoe(distPx: Double): Boolean = distPx >= foeClearTiles * 32.0
  def shouldChase(distTiles: Double, chaseTiles: Double): Boolean =
    distTiles <= chaseTiles
  def shouldLeash(distFriendTiles: Double, leashTiles: Double, distFriendFoePx: Double, distUnitFoePx: Double, alignedAway: Boolean): Boolean =
    distFriendTiles > leashTiles && distFriendFoePx > distUnitFoePx && alignedAway
  def alignedAway(unitPx: Mathematics.Points.Pixel, friendPx: Mathematics.Points.Pixel, foePx: Mathematics.Points.Pixel): Boolean =
    (friendPx.x - unitPx.x) * (unitPx.x - foePx.x) + (friendPx.y - unitPx.y) * (unitPx.y - foePx.y) > 0

  /** Duo cohesion pull (owner order, 2Drag_v_3Zeal): with one live mate
    * left the duo drifts apart into solo duels - the pick splits,
    * shared volleys stop, and the grind is lost one hull at a time.
    * Past the pack band the escape drifts back toward the mate instead
    * of across the map. The pull itself never steps closer to the
    * chaser - that gate lives beside the caller, next to the leash.
    */
  def shouldCohere(mateCount: Int, mateDistTiles: Double, leashTiles: Double): Boolean =
    mateCount == 1 && mateDistTiles > leashTiles
  def escapeYield(stepPixels: Double, escapeTiles: Double): Double =
    Math.max(stepPixels, escapeTiles * 32.0)
  def shouldRefreshHeading(profile: KiteProfile, lastFrame: Int, frame: Int): Boolean =
    frame < lastFrame || frame - lastFrame >= profile.steadyHoldFrames
  def holdsHeading(freshRadians: Double, heldRadians: Double, coneRadians: Double): Boolean =
    Math.abs(Maff.normalizePiToPi(freshRadians - heldRadians)) <= coneRadians

  /** Unthreatening-duel band, in tiles (owner order, DragZeal): past
    * this only a closing blade draws a kite - standing still or looking
    * away past seventy degrees is not closing. Sits just outside the
    * 2.0 slowlot floor, so the margin owns every frame inside it. */
  val unthreateningDuelTiles: Double = 2.1

  /** Stillness bar, in pixels per frame (owner order, same duel): the
    * same standstill the engage leg reads - a duelist gliding slower
    * than this is not pressing anyone. */
  val unthreateningStillPx: Double = 1.0

  /** Unthreatening press (pure flags for the suite): a dragoon holds
    * instead of kiting a melee duelist past the band that stands still
    * or looks away - the duel below owns those frames (shoot or close,
    * never yield). Inside the band, non-melee victims and
    * non-dragoons keep today's legs. */
  def holdsUnthreatening(isDragoon: Boolean, victimMelee: Boolean, distTiles: Double, victimStill: Boolean, victimFacingAway: Boolean): Boolean =
    isDragoon && victimMelee && distTiles > unthreateningDuelTiles && (victimStill || victimFacingAway)

  /** Stuck window, in frames (owner order, Drag_v_Zeal body-block):
    * move orders into a wall of blades go nowhere - trying to move
    * with an unchanged pixel past this long is the fan failing
    * physically instead of geometrically. Same four frames as the
    * formation stall nudge: a step covers tiles by then, and only a
    * glued hull still stands. */
  val stuckFrames: Int = 4
  def stuckToPlant(tryingToMove: Boolean, unchangedFrames: Int): Boolean =
    tryingToMove && unchangedFrames >= stuckFrames

  /** Arrived band, in pixels (owner order, 1v1 legs): a held spot
    * closer than this is stood-on, not a destination - holding it
    * would park the hull instead of steadying it. */
  val spotArrivedPx: Double = 32.0

  /** Spot hysteresis (pure pixels for the suite): the held destination
    * stands while the hull still walks somewhere near it - arrived
    * releases (a stood-on point is no destination), turned past the
    * cone releases (the duel faces a new fight), inside the cone
    * holds. The seam re-checks the gates (walkable, reasonable,
    * corridor, edge, away) beside this; the kernel only answers
    * whether the fresh pick still walks near the held one. */
  def holdsSpot(prevSpot: Pixel, from: Pixel, freshSpot: Pixel, coneRadians: Double): Boolean =
    from.pixelDistance(prevSpot) > spotArrivedPx &&
      holdsHeading(from.radiansTo(freshSpot), from.radiansTo(prevSpot), coneRadians)

  /** Wall slide, in radians: a cruise ending in a wall turns square along
    * it instead of pressing it - speed is useless into a dead end. */
  val wallSlideRadians: Double = Math.PI / 2
  /**
   * Pick the wall-slide side (pure flags for the suite): the free side
   * farther from the foe; ties go left. None when both slide rays are
   * blocked - press and volley, there is nowhere to slide to.
   */
  def pickWallSlide(leftBlocked: Boolean, rightBlocked: Boolean, leftFarther: Boolean): Option[Double] =
    if ( ! leftBlocked && (rightBlocked || leftFarther)) Some(wallSlideRadians)
    else if ( ! rightBlocked) Some(-wallSlideRadians)
    else None
  /** Runway depth past a flee point, in tiles (owner order, 1DragWounded):
   * slide and scan rays read ten - a perpendicular wall or a tree line
   * anywhere on a candidate ray turns the flight into a pocket and the
   * volley after never comes. The straight cruise reads its own
   * twelve-tile ray instead (rayClear below). */
  val runwayNearTiles: Double = 2.0
  val runwayFarTiles: Double = 10.0
  /**
   * Runway check (pure geometry over a walkability read): every whole
   * tile from the flee point out to the far depth must stay walkable,
   * or running on parks the next flight in a pocket and the volley
   * after it never comes. The seam feeds live tile reads; suites pin a
   * wall with a lambda. A zero-length ray checks the spot itself.
   */
  def hasRunway(from: Pixel, to: Pixel, walkable: Tile => Boolean): Boolean = {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val dist = math.hypot(dx, dy)
    val ux = if (dist <= 0) 0.0 else dx / dist
    val uy = if (dist <= 0) 0.0 else dy / dist
    val steps = math.max(1, math.round(runwayFarTiles).toInt)
    (1 to steps).forall(i => {
      val along = i * 32.0
      walkable(Pixel((to.x + ux * along).toInt, (to.y + uy * along).toInt).tile)
    })
  }
  /**
   * Flee direction check (owner order, 1DragWounded): a flee point
   * closer to the chaser than we stand is not an escape - it walks
   * into the mouth. Lateral holds keep the range; only strictly
   * closer fails the spot so the search looks elsewhere instead.
   */
  def fleesAway(from: Pixel, to: Pixel, foe: Pixel): Boolean =
    to.pixelDistance(foe) >= from.pixelDistance(foe)
  /** Roam-scan fan, in rays: when the straight cruise and both square
   * turns are gone, sample the ring and take the farthest safe ray. */
  val scanDirs: Int = 8
  /** Map-edge margin, in tiles: escape rays ending inside this of the
   * border herd the hull into the edge instead of away from the
   * chase - 1Drag_v_4Zeal died on the east edge running from four
   * zealots. Inside the margin reads as blocked, so the ring picks
   * an inland ray instead. */
  val edgeMarginTiles: Int = 4
  /** Edge-clear (pure tiles for the suite): endpoints outside the
   * margin on all four sides count, border-hugging ones do not. */
  def clearOfEdge(tileX: Int, tileY: Int, mapTilesW: Int, mapTilesH: Int, marginTiles: Int = edgeMarginTiles): Boolean =
    tileX >= marginTiles && tileY >= marginTiles && tileX < mapTilesW - marginTiles && tileY < mapTilesH - marginTiles
  /**
   * Open directions (pure count for the suite): how many ring rays run
   * clear past the horizon. Geometry never changes mid-game, so the
   * count reads the map once per spot instead of hiding in files. An
   * away vector narrows the count to onward rays (never back toward
   * the chaser): lateral orbits still count, retreats do not.
   */
  def escapesFrom(
    from: Pixel,
    walkable: Tile => Boolean,
    rays: Int = scanDirs,
    horizonTiles: Double = escapeStrideTiles,
    away: Option[(Double, Double)] = None): Int = {
    val cone = away.flatMap { case (ax, ay) =>
      val ad = math.hypot(ax, ay)
      // No direction to narrow to: a zero vector counts every ray instead
      // of dividing by zero into NaN silence.
      if (ad <= 0.0) None else Some((ax / ad, ay / ad))
    }
    (0 until rays).count(i => {
      val a = i * 2 * math.Pi / rays
      val ux = math.cos(a)
      val uy = math.sin(a)
      val onward = cone.forall { case (cx, cy) => ux * cx + uy * cy >= 0.0 }
      val steps = math.max(1, math.round(horizonTiles).toInt)
      onward && (1 to steps).forall(s => {
        val along = s * 32.0
        walkable(Pixel((from.x + ux * along).toInt, (from.y + uy * along).toInt).tile)
      })
    })
  }
  /**
   * Onward escape (pure flags for the suite, owner order, 1Drag_v_4Zeal):
   * the backtrack toward the chaser is no escape - a pocket mouth
   * reads open because the way back is clear, but fleeing is about
   * the way forward. At least one clear ray with a component away
   * from the foe, or the candidate herds the hull into the trap one
   * stride at a time.
   */
  def onwardEscape(from: Pixel, foe: Pixel, walkable: Tile => Boolean, rays: Int = scanDirs, horizonTiles: Double = escapeStrideTiles): Boolean = {
    val ax = from.x - foe.x
    val ay = from.y - foe.y
    if (ax == 0 && ay == 0) return true

    escapesFrom(from, walkable, rays, horizonTiles, away = Some((ax.toDouble, ay.toDouble))) >= 1
  }
  /**
   * Corridor check (pure geometry over the resource seam): every tile
   * of the ray must clear every mineral and geyser ring - a clear
   * destination past a mineral line still walks the hull through the
   * field. Used by the scan and the cruise alike, so the flight never
   * enters what the endpoint ban alone cannot see.
   */
  def corridorClear(from: Pixel, to: Pixel, minerals: Seq[Pixel], geysers: Seq[Pixel]): Boolean = {
    val dist = from.pixelDistance(to)
    val steps = math.max(1, math.round(dist / 32.0).toInt)
    val dx = if (dist <= 0) 0.0 else (to.x - from.x) / dist
    val dy = if (dist <= 0) 0.0 else (to.y - from.y) / dist
    (0 to steps).forall(i => {
      val along = i * 32.0
      IsReasonablePositionToRun.clearOfResources(
        Pixel((from.x + dx * along).toInt, (from.y + dy * along).toInt),
        minerals,
        geysers)
    })
  }
  /**
   * Escape scan (pure geometry over walkability reads): sample a ring
   * of rays around the hull and take the walkable, runway-clear pixel
   * farthest from the chaser. Resource-adjacent candidates never win
   * (owner order, 1Drag_v_4Zeal): a mineral clump on the best ray sends
   * the flight around the fields instead of wedging between them.
   * Deterministic (fixed ring, first max wins), so the pick holds
   * instead of jittering while the chaser moves. Boxed-in finds nothing
   * and the press stands its ground.
   *
   * Farthest-tile sweep (owner order, 1DragWounded): the ring ranks by
   * air distance, which lies across walls - a ray past the foe reads
   * far while its ground road runs back through the pocket. Every
   * walkable tile inside eight tiles ranks by ground road from the
   * foe instead: the longest road wins, air distance breaks ties
   * (deterministic, first max wins). The caller passes its own ground
   * pixels reader; the sweep below samples the same walkable band,
   * so no new map reads enter the kernel.
   */
  def scanEscape(
    from: Pixel,
    foe: Pixel,
    stridePx: Double,
    walkable: Tile => Boolean,
    minerals: Seq[Pixel] = Seq.empty,
    geysers: Seq[Pixel] = Seq.empty,
    groundRoad: (Pixel, Pixel) => Double = (_, _) => -1.0): Option[Pixel] = {
    sweepFarthest(from, foe, stridePx, walkable, minerals, geysers, groundRoad).orElse({
      val cands = (0 until scanDirs).map(i => {
        val a = i * 2 * math.Pi / scanDirs
        from.radiateRadians(a, stridePx)
      }).filter(p =>
        walkable(p.tile) && hasRunway(from, p, walkable) &&
          IsReasonablePositionToRun.clearOfResources(p, minerals, geysers) &&
          corridorClear(from, p, minerals, geysers) &&
          onwardEscape(p, foe, walkable))
      cands.reduceOption((a, b) => if (a.pixelDistance(foe) >= b.pixelDistance(foe)) a else b)
    })
  }

  /**
   * Farthest-road sweep (pure tiles for the suite, owner order,
   * 1DragWounded): every walkable tile inside eight tiles ranks by
   * ground road from the foe - the longest road wins, air distance
   * breaks ties (deterministic scan order, first max wins).
   * Resource-adjacent tiles never win, like the ring above;
   * unwalkable tiles never enter. A negative road means no reader -
   * the ring below decides alone, exactly as before.
   */

  /** Goal validity, in frames (owner order, 2Drag_v_3Zeal): at most
   * this long inside the two-tile deadband - then the hull re-picks
   * instead of milling on a stale point while the presser closes. */
  val kiteGoalFrames: Int = 7

  /** Re-pick deadband, in tiles (owner order, 2Drag_v_3Zeal): inside
   * this of the goal the hull holds its pick through jitter - outside
   * it the gap proves the duel, so a fresh pick never donates a
   * walk-in. */
  val kiteGoalTiles: Double = 2.0

  /** Sweep band, in tiles (owner order, 1DragWounded): one approach
   * only - every walkable tile inside this of the hull ranks by
   * ground road from the foe. Same band the eligible legs read when
   * they ask for the farthest road. */
  val sweepTiles: Int = 8

  def sweepFarthest(
    from: Pixel,
    foe: Pixel,
    stridePx: Double,
    walkable: Tile => Boolean,
    minerals: Seq[Pixel],
    geysers: Seq[Pixel],
    groundRoad: (Pixel, Pixel) => Double): Option[Pixel] = {
    val radiusTiles = math.max(1, math.min(sweepTiles, math.round(stridePx / 32.0).toInt))
    var best: Option[Pixel] = None
    var bestRoad = -1.0
    var bestAir = -1.0
    var tx = from.tile.x - radiusTiles
    while (tx <= from.tile.x + radiusTiles) {
      var ty = from.tile.y - radiusTiles
      while (ty <= from.tile.y + radiusTiles) {
        val tile = Tile(tx, ty)
        if (tile.valid && walkable(tile) &&
          IsReasonablePositionToRun.clearOfResources(tile.center, minerals, geysers)) {
          val road = groundRoad(tile.center, foe)
          if (road >= 0) {
            val air = tile.center.pixelDistance(foe)
            if (road > bestRoad || (road == bestRoad && air > bestAir)) {
              best = Some(tile.center)
              bestRoad = road
              bestAir = air
            }
          }
        }
        ty += 1
      }
      tx += 1
    }

    best
  }

  /** Escape stride, in tiles (owner order, watched game): run 12 tiles
   * straight or subtly near it - the horizon that steadies the heading
   * instead of spinning it. Longer strides commit through the
   * order-continuation dedup (no re-issue inside the cone), so
   * direction changes stay subtle while the chaser still gets
   * re-aimed every stride. First entry of the forward ladder below. */
  val escapeStrideTiles: Double = 12.0

  /**
   * Forward lengths (owner order, 1DragWounded): one approach only -
   * forward rays of different lengths from the away heading, longest
   * first. The fan commits to the target it has instead of re-deriving
   * the side every frame; every length reads the same turn ladder,
   * so the only choice is how far forward, never which way.
   */
  val forwardStrides: Seq[Double] = Seq(12.0, 6.0, 3.0)

  /**
   * Flee-direction hold (pure pixels for the suite, owner order,
   * 1DragWounded): the step must keep the flee direction - a stride
   * toward the foe feeds the grind it flees, so only steps at least
   * as far from the foe as we stand count. The retreat exception:
   * standing already six-plus tiles off, even a closing step keeps
   * a safe berth - the hull is out, not in.
   */
  val retreatBerthTiles: Double = 6.0

  def holdsFleeDirection(fromDistPx: Double, stepDistPx: Double, berthPx: Double): Boolean =
    stepDistPx >= fromDistPx || fromDistPx >= berthPx
  /**
   * Escape fallback strides, in tiles (owner order, Drag_v_Zeal mill):
   * when no full stride fits, shorten instead of standing - six tiles,
   * then three, best first. A short real step beats a frozen hull, and
   * the nearer-step veto below still refuses steps toward the foe.
   */
  val escapeFallbackTiles: Seq[Double] = Seq(6.0, 3.0)
  /**
   * Crowd valve (owner order, Drag_v_Zeal mill): when even the short
   * strides find nothing, take up to this many nearest foes inside
   * this radius and walk this far straight away from their centroid -
   * the last resort before standing, never into the foe by
   * construction (the caller still checks walkable, reachable and
   * farther-than-now, and the nearer-step veto stands behind it).
   */
  val crowdValveRadiusTiles: Double = 6.0
  val crowdValveFoes: Int = 2
  val crowdValveTiles: Double = 4.0
  /** Centroid flee spot (pure pixels for the suite): the point a full
   * stride past our pixel on the ray away from the foes centroid.
   * Empty foes read as our own pixel - the caller only calls it with
   * a live pack, never blind. */
  def centroidAway(own: Pixel, foes: Seq[Pixel], stridePx: Double): Pixel = {
    if (foes.isEmpty) return own

    val cx = foes.map(_.x.toDouble).sum / foes.size
    val cy = foes.map(_.y.toDouble).sum / foes.size
    val base = own.radiansTo(Pixel(cx.toInt, cy.toInt))
    own.radiateRadians(base + math.Pi, stridePx)
  }
  /**
   * Last resort (owner order, Drag_v_Zeal): one tile straight away
   * from the nearest melee foe - a real step beats a frozen hull, and
   * the nearer-step veto at the call site still refuses steps toward
   * the designated victim. The caller only calls it with a live
   * blade; same-spot reads radiate south by construction.
   */
  def fleeMelee(own: Pixel, foe: Pixel, tiles: Double = 1.0): Pixel = {
    val base = own.radiansTo(foe)
    own.radiateRadians(base + math.Pi, tiles * 32.0)
  }
  /**
   * Straight ray check (pure geometry over a walkability read): every
   * whole tile 1..tiles from the hull along the ray stays walkable.
   * The horizon IS the check - a wall anywhere on it turns the cruise
   * subtly instead of pressing in. A zero-length ray checks the spot
   * itself.
   */
  def rayClear(from: Pixel, to: Pixel, walkable: Tile => Boolean, tiles: Double = escapeStrideTiles): Boolean = {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val dist = math.hypot(dx, dy)
    if (dist <= 0) return walkable(from.tile)

    val ux = dx / dist
    val uy = dy / dist
    val steps = math.max(1, math.round(tiles).toInt)
    (1 to steps).forall(i => {
      val along = i * 32.0
      walkable(Pixel((from.x + ux * along).toInt, (from.y + uy * along).toInt).tile)
    })
  }
  /** Shallow escape step, in radians: 15 degrees. Square spins lose the
   * loop (watched game) - adjust subtly first, square only when every
   * subtle ray is gone. */
  val shallowRadians: Double = math.Pi / 12
  val shallowSteps: Int = 2
  /**
   * Escape turn pick (pure geometry over a clearance read): the
   * straight cruise first, then subtle turns alternating to the
   * foe-far side, out to two shallow steps - square is NOT here, it
   * stays the proven last resort below. Deterministic (fixed order,
   * first clear wins), so the pick holds instead of jittering while
   * the chaser moves. Nothing clear returns None and the slide below
   * owns the frame.
   */
  def pickEscapeTurn(from: Pixel, baseRadians: Double, stridePx: Double, preferLeft: Boolean, clear: Pixel => Boolean): Option[Double] =
    escapeTurnLadder(preferLeft).collectFirst { case t if clear(from.radiateRadians(baseRadians + t, stridePx)) => t }

  /** Escape ladder (pure order for the suite): straight first, then
    * subtle turns alternating to the foe-far side. Shared with the
    * previous-destination preference below, so the fan and the hold
    * rank the same turns. */
  def escapeTurnLadder(preferLeft: Boolean): Seq[Double] = {
    val lefts = (1 to shallowSteps).map(i => i * shallowRadians)
    val rights = (1 to shallowSteps).map(i => -i * shallowRadians)
    0.0 +: (if (preferLeft) lefts.zip(rights).flatMap(p => Seq(p._1, p._2))
    else rights.zip(lefts).flatMap(p => Seq(p._1, p._2)))
  }

  /** Previous-destination preference (pure pixels for the suite):
   * nearest candidate to where the hull already walks wins -
   * re-deriving the side every frame from a jittering chaser turns
   * forever instead of cruising, so the fan commits to the target it
   * has instead of voting a new one. Ties keep the earlier turn
   * (the ladder order above), emptiness stays empty. Distances arrive
   * precomputed by the seam (ground pixels, never air cuts past legs).
   * Inward steps never win (owner order, 1DragWounded): a stride
   * toward the foe feeds the grind it flees - the flee direction is
   * a precondition, never a tiebreak, so a pocketed hull shortens
   * its stride instead of stepping in.
   */
  def nearestToPrev(candidates: Seq[(Pixel, Double)]): Option[Pixel] =
    candidates.reduceOption((a, b) => if (a._2 <= b._2) a else b).map(_._1)

  // Duel ownership.
  def duelInReach(hasContact: Boolean, hasHittable: Boolean, seenNear: Boolean): Boolean =
    hasContact || hasHittable || seenNear
  def loneBladeDuel(gunsNear: Boolean, meleeChase: Boolean, melee: Boolean): Boolean =
    ! gunsNear && meleeChase && ! melee
  def shouldTradeContact(unitTopSpeed: Double, fastestBladeSpeed: Double): Boolean =
    fastestBladeSpeed >= unitTopSpeed

  // Blade duel (melee specialists read the same engine).
}
