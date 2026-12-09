package Micro.Actions.Combat.Decisioning.Combat.Search

import Lifecycle.{PerGame, With}
import Debugging.Probe
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Agency.Commander
import Micro.Targeting.SearchSpots
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

import scala.collection.mutable

/**
 * Endgame search (owner order: when no enemy is known anywhere, go
 * looking instead of standing): two last-known spots, halves of the
 * pack each. Spots rank ever-seen enemies (alive or dead - a death
 * site may still harbor the pack) by recency; a spot counts as checked
 * once our own vision covered it after the enemy was last seen there,
 * so verified ghosts are never re-walked while fresh trails re-arm
 * themselves. Checked-out, the halves sweep the stalest walkable
 * ground instead of milling. Reachability is a land path, never a
 * straight line: ground hulls skip spots no ground path reaches
 * (baseless UMS maps have no start locations to reason from), fliers
 * check everything. UMS only: ladder columns ride the march, and
 * macro games must not chase remembered contacts. Visible contact
 * owns the frame outright, fresh memories belong to the hunt -
 * this owns only the nothing-known case the Walk gait used to stand
 * through until the clock ran out.
 */
object SearchBehavior extends PerGame with Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && ! Protoss.Reaver(unit) && unit.canMove && ! unit.loaded
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && ! Protoss.Reaver(unit) && unit.canMove && ! unit.loaded
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Latched spots by unit (reset per game): the search holds its
    * committed spot through sight and freshness flicker instead of
    * re-picking every frame. Roam spots additionally ride out
    * distant sighting blips - only the spot going visible, arrival,
    * or the hold window releases them. */
  private val searchSpots = mutable.HashMap[Int, (Pixel, Int, Boolean)]()

  override def reset(): Unit = { searchSpots.clear(); tabuTiles.clear() }

  /** Candidate pool cap: ranked spots past this never assign - the
    * pack checks the hottest trails, not the archive. */
  val spotPoolLimit: Int = 6

  /** Latched search hold, in frames: a committed spot is walked down
    * this long before the line re-picks - long enough to arrive
    * anywhere on a UMS map, short enough to never roam a ghost
    * until the clock runs out. */
  val searchHoldFrames: Int = 480

  /** Latched search arrival, in tiles: this close to the spot counts
    * as checked - the next frame picks a fresh trail instead. */
  val searchArriveTiles: Double = 2.0

  /** Checked-spot tabu, in frames (owner order 2026-12-09, 5Drag
    * stall): a walked-down spot that held the pack 3600 frames latches
    * the same stalest tile forever - arrival expires the hold, the
    * re-pick returns the identical spot, nothing ever progresses.
    * An arrived spot stays out of every pick for two hold windows, so
    * arrival means coverage and the sweep must move on. */
  val tabuFrames: Int = 960

  /** Checked tiles by unit (reset per game): arrived spots with their
    * expiry frames - rank, memory walk-down and roam all read it. */
  private val tabuTiles = mutable.HashMap[Int, ((Int, Int), Int)]()

  /** Tabu read (pure flags for the suite): an unexpired arrival
    * blocks the tile, an expired one (or none) never does. */
  def tabuBlocks(expiryFrame: Int, nowFrame: Int): Boolean =
    nowFrame < expiryFrame

  /**
   * Roam release (pure flags for the suite, owner order,
   * Drag_v_LingsUpg): a committed roam holds through distant sighting
   * blips - only the spot going visible with nothing left on it,
   * arrival, or the hold window releases it. Walking away from a
   * visible spot that holds the enemy would donate the contact the
   * sweep just found: with a foe inside ten tiles the line keeps
   * walking at it, intending to attack, instead of re-picking away.
   */
  def releaseRoam(spotVisibleNow: Boolean, spotHasEnemy: Boolean, arrived: Boolean, heldFrames: Int): Boolean =
    (spotVisibleNow && ! spotHasEnemy) || arrived || heldFrames > searchHoldFrames

  /**
   * Search release (pure flags for the suite): a latched spot releases
   * to any live sighting (the duel or the fresh pick owns it outright),
   * on arrival, or when the hold outlives its window - then the line
   * re-picks instead of marching at a ghost until the clock runs out.
   * Only visible enemies release: a sensed-but-unseen foe is declined
   * by the duel, so dropping the latch mills the pack instead of
   * walking the hider down until it shows.
   */
  def releaseSearch(hasVisibleEnemies: Boolean, arrived: Boolean, heldFrames: Int): Boolean =
    hasVisibleEnemies || arrived || heldFrames > searchHoldFrames

  /**
   * Walk-down eligibility (pure flags for the suite, mirrors the
   * HuntBehavior gate beside it): the endgame walk-down chases live
   * tracks - visible or predicted-nearby - never busted ghosts. A
   * memory we already verified empty roams through rank instead of
   * re-walking the same tile, while a moved-but-real hider still
   * draws the walk-down through its fresh prediction.
   */
  def walkdownable(likelyStillThere: Boolean): Boolean =
    likelyStillThere

  /**
   * Walk-down reachability (pure flags for the suite): the pick needs
   * a land road, like every ranked and roam spot already does - fliers
   * check everything, ground hulls never march into a wall corner.
   */
  def walkdownReachable(isFlying: Boolean, pathExists: Boolean): Boolean =
    isFlying || pathExists

  /**
   * Mop-up ownership (pure flags for the suite, mirrors HuntBehavior):
   * endgame search owns the frame only with contact history (a forming
   * pack with nothing ever seen dresses out instead of roaming blind),
   * zero fresh memories (they belong to the hunt, which only runs
   * blind) and zero visible enemies (any live sighting belongs to the
   * duel, the march or the fresh pick - a walk-down through a live
   * fight only trades the duel's feet for a second opinion). Lone
   * walk-downs belong to the duel and the march (ChaseVisible), never
   * to the mop-up.
   */
  def shouldSearch(
    umsMode: Boolean,
    isWarrior: Boolean,
    isReaver: Boolean,
    canMove: Boolean,
    hasVisibleEnemies: Boolean,
    freshExists: Boolean,
    hasHistory: Boolean,
    roamHeld: Boolean = false,
    stuck: Boolean = false): Boolean =
    umsMode && isWarrior && ! isReaver && canMove && hasHistory &&
      (roamHeld || stuck || (! freshExists && ! hasVisibleEnemies))

  /**
   * Lone hull (thin game read over the squad): no other living warrior
   * beside it - squadless counts as lone. Read by the forming-line dress
   * veto and the unclaimed-frame mop-up in WalkStage.
   */
  def isLone(unit: FriendlyUnitInfo): Boolean =
    ! unit.squad.exists(squad => squad.units.exists(o => o.id != unit.id && o.alive && o.unitClass.isWarrior))

  /**
   * No-search radius, in tiles (owner order, DragZeal standing deaths):
   * the whole Search family - roam, walk-down, loaded hold and every
   * derivative - never runs while any alive enemy stands inside ten
   * tiles. The duel owns those frames instead of posing through
   * contact: a blip that close is either a live press the duel must
   * answer or nothing at all, never a search.
   */
  val searchNoContactTiles: Double = 10.0

  /** Clear skirts (pure pixels for the suite): every known hostile must
    * stand past the no-search band, or the duel owns the frame. */
  def noEnemyNear(distancesPx: Seq[Double]): Boolean =
    distancesPx.forall(_ > searchNoContactTiles * 32.0)

  /** Stuck window, in frames (owner order, Drag_v_LingsUpg): a hull
    * that hasn't changed position this long isn't holding - it's hung.
    * Volley plants own their frames through the duel, never through
    * the mop-up, so an unmoved hull with no contact, no fresh trail
    * and no designated victim belongs to the sweep instead of the
    * march mill. */
  val stuckSearchFrames: Int = 10
  def stuckToSearch(unchangedFrames: Int): Boolean =
    unchangedFrames >= stuckSearchFrames

  /** Sample count per roam pick (owner order, Drag_v_LingsUpg endgame):
    * fifty random map tiles per pick - enough that an unexplored or far
    * tile almost always qualifies, cheap enough to run every pick. */
  val roamSamples: Int = 50

  /**
   * Stuck mop-up ownership (pure flags for the suite): an unmoved
   * UMS hull with no contact inside the no-search band, no fresh
   * trail and no visible designated victim belongs to the sweep even
   * under a held dress - the march mill owns feet that go nowhere. A
   * ghost designation never protects the mill: only a live target
   * does. Retreat, live contact, fresh trails and duels keep their
   * frames; ladder never fires (the legs below gate on UMS anyway,
   * so nothing to walk). Busted tracks never count as contact:
   * checked-empty is not a press.
   */
  def stuckMopUp(
    umsMode: Boolean,
    unchangedFrames: Int,
    retreatHeld: Boolean,
    nearestEnemyTiles: Double,
    freshExists: Boolean,
    hasTarget: Boolean): Boolean =
    umsMode && ! retreatHeld && ! hasTarget &&
      stuckToSearch(unchangedFrames) &&
      nearestEnemyTiles >= searchNoContactTiles &&
      ! freshExists

  def run(unit: FriendlyUnitInfo, roamHeld: Boolean = false, stuck: Boolean = false): Boolean = {
    // All gates live beside the suite - run only feeds them. Lone
    // walk-downs belong to the duel and the march (ChaseVisible):
    // the mop-up never walks a visible foe down, pack or no pack.
    // No searching under fire (owner order, DragZeal): any alive enemy
    // inside ten tiles hands the frame to the duel, the march or the
    // retreat instead - the Search legs hold their fire AND their feet
    // rather than posing or roaming through contact. This retires the
    // loaded hold below outright: a hittable gun is always inside ten
    // tiles, so the duel's own Volley owns every volley now.
    // Ghost veto (owner order, 4Drag_v_Lings endgame): an unseen
    // memory inside ten tiles is no press - it vetoed the walk-down
    // while nothing hunted it (stale past the 72f hunt hold), so the
    // endgame rotted on won games. A live press inside ten is always
    // visible; ghosts never veto on UMS. Untouchables never veto
    // either (owner order, stuck-visible endgame): a seen foe with no
    // land road cannot be dueled through the wall, so the roam walks
    // reachable ground instead of posing at it. Ladder keeps today's
    // reads.
    val vetoEnemies = unit.matchups.enemies.view.filter(_.alive)
      .filter(e => ! With.umsMode || (e.visible && unit.hasLandPathTo(e)))
    if ( ! noEnemyNear(vetoEnemies.map(e => unit.pixelDistanceEdge(e)).toSeq)) return false

    val gate = shouldSearch(
      With.umsMode,
      unit.unitClass.isWarrior,
      Protoss.Reaver(unit),
      unit.canMove && ! unit.loaded,
      With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
      HuntBehavior.huntables(unit).exists(t =>
        HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding)),
      With.units.everEnemy.nonEmpty,
      roamHeld,
      stuck)
    // Latched search (owner order, ZDLings Walk/Search flap): once the
    // search owns a frame it holds its spot through sight and freshness
    // flicker - re-picking every frame trades the march between the
    // vicinity and a fresh spot and neither arrives. Foe walk-downs
    // release to any live sighting (the duel or the fresh pick owns
    // it), on arrival, and when the hold outlives its window. Roam
    // spots additionally ride out distant blips (owner order,
    // Drag_v_LingsUpg): only the spot going visible, arrival, or the
    // window releases the sweep - a far-off sighting belongs to the
    // squad hunt, never to a re-pick. State rides the object,
    // reset per game. Only visible enemies release a walk-down:
    // sensed-but-unseen foes are declined by the duel, so the
    // walk-down holds them.
    searchSpots.get(unit.id).foreach { case (pixel, frame, isRoam) =>
      val arrived = unit.pixelDistanceCenter(pixel) <= searchArriveTiles * 32.0
      // Busted spot (owner order 2026-12-09, Upg stare-down): the
      // latched destination is under live vision right now with
      // nothing left within ten tiles - the brown-background memory
      // is wrong, drop it and pick a new target instead of standing
      // around staring at it. Checked-empty tabus like an arrival.
      // A visible spot that still holds the enemy never releases the
      // roam (owner order, Drag_v_LingsUpg): the line walks at the foe
      // intending to attack it instead of re-picking away from a
      // contact it just found.
      val foesNearSpot = With.units.enemy.count(e => e.alive && e.totalHealth >= 1 && e.pixelDistanceCenter(pixel) <= SearchSpots.bustTiles * 32.0)
      val spotVisible = pixel.tile.valid && pixel.tile.visible
      val busted = SearchSpots.spotBusted(spotVisible, foesNearSpot)
      val released =
        if (isRoam) releaseRoam(spotVisible, foesNearSpot > 0, arrived, With.frame - frame) || busted
        else releaseSearch(
          hasVisibleEnemies = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
          arrived = arrived,
          heldFrames = With.frame - frame) || busted
      if (released) {
        searchSpots.remove(unit.id)
        // Checked means checked: an arrived or visibly-empty spot stays
        // out of every pick for two hold windows instead of re-latching
        // the same stalest tile until the clock runs out. Hold-expiry
        // without arrival bans nothing - unvisited ground stays eligible.
        if (arrived || busted) tabuTiles(unit.id) = ((pixel.tile.x, pixel.tile.y), With.frame + tabuFrames)
      }
    }
    val held = searchSpots.contains(unit.id)
    if ( ! gate && ! held) return false

    val spot = if (held) searchSpots.get(unit.id).map { case (pixel, _, _) => (pixel, "held") }
      else pickSpot(unit)
    spot match {
      case None =>
        searchSpots.remove(unit.id)

        false
      case Some((pixel, where)) =>
        if ( ! held) searchSpots(unit.id) = (pixel, With.frame, where == "roam")
        if ((With.frame + unit.id) % 96 == 0)
          Debugging.Probe.note("Search", unit.id, s"$where at=${pixel.x},${pixel.y}")
        unit.agent.act("Search")
        unit.agent.toAttack = None
        unit.agent.toAttackSource = "search"
        Commander.attackMove(unit, pixel)

        true
    }
  }

  private def pickSpot(unit: FriendlyUnitInfo): Option[(Pixel, String)] = {
    val mates = unit.squad.map(_.units.filter(u => u.alive && u.unitClass.isWarrior)).getOrElse(Seq(unit))
    val ids = mates.map(_.id).toSeq
    if (ids.isEmpty) return None

    // Checked tiles stay out (owner order 2026-12-09): arrived spots
    // are coverage, not candidates - the sweep must move on.
    val blocked: Set[(Int, Int)] = tabuTiles.get(unit.id)
      .filter { case (_, expiry) => tabuBlocks(expiry, With.frame) }.map(_._1).toSet

    // Nearest-enemy walk-down (owner order, UMS endgame): with any
    // live enemy known anywhere, walk the nearest one down instead of
    // splitting the pack across memory halves or roaming stale ground -
    // the duel owns the shot once in reach. Visible foes first (a stale
    // memory never outranks a live sighting); statics stay with the
    // static doctrine, workers never seed a search. Busted ghosts never
    // draw the walk-down (UMS ghost): a memory we already verified empty
    // roams through rank instead - only live tracks count.
    // Lone hulls read the same rule for no one: a hull with no pack has
    // no vanguard to walk out, so the far veto below does not apply.
    // Every pick needs a road (UMS stall): a remembered foe with no
    // land path must not draw an attack-move that clamps across a wall
    // corner and hangs the order - rank and roam check the path, the
    // walk-down takes the same gate instead of marching blind.
    // Checked memories stay out: an arrived-then-rearmed ghost re-walks
    // through rank instead of pinning the pack on its pixel (Drag
    // stall: one memory drew 3400 frames). Visible foes never block -
    // live contact always draws the walk-down.
    val visibleFoes = With.units.enemy.view.filter(e =>
      e.alive && e.visible && unit.canAttack(e) && ! e.unitClass.isWorker &&
        ! (e.unitClass.isCombatBuilding && e.unitClass.attacksGround))
    Maff.minBy(visibleFoes)(unit.pixelDistanceEdge(_))
      .filter(foe => walkdownReachable(unit.flying, With.paths.groundPathExists(unit.tile, foe.tile)))
      .filter(foe => unit.hasLivePathTo(foe.pixel))
      .orElse(Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && unit.canAttack(e) && ! e.unitClass.isWorker &&
          ! (e.unitClass.isCombatBuilding && e.unitClass.attacksGround) &&
          walkdownable(e.likelyStillThere)))(unit.pixelDistanceEdge(_))
        .filter(foe => walkdownReachable(unit.flying, With.paths.groundPathExists(unit.tile, foe.tile)))
        .filter(foe => unit.hasLivePathTo(foe.pixel))
        .filter(foe => ! blocked.contains((foe.pixel.tile.x, foe.pixel.tile.y))))
      .foreach(foe => return Some((foe.pixel, "foe")))

    val spots = enemySpots()
    val ranked = SearchSpots.rank(spots, seenByUs(spots), With.frame)
    val assigned = SearchSpots.assign(ids, SearchSpots.tabu(reachable(unit, ranked), blocked))
    assigned.get(unit.id).map { case (tx, ty) => (Tile(tx, ty).center, "foe") }
      .orElse(roamSpot(unit, ids, blocked))
  }

  /** Last-known enemy pixels, alive or dead, with their frames. */
  private def enemySpots(): Seq[(Int, Int, Int)] =
    With.units.everEnemy.toSeq.flatMap(e =>
      if (e.unitClass.isWorker) None
      else Some((e.tile.x, e.tile.y, e.lastSeen)))

  /** Our vision frames for the spot tiles (checked = covered after). */
  private def seenByUs(spots: Seq[(Int, Int, Int)]): Map[(Int, Int), Int] =
    spots.map { case (tx, ty, _) =>
      val tile = Tile(tx, ty)
      (tx, ty) -> (With.frame - With.grids.lastSeen.framesSince(tile))
    }.toMap

  /** Spots a ground hull can actually walk to (fliers check everything). */
  private def reachable(unit: FriendlyUnitInfo, ranked: Seq[(Int, Int)]): Seq[(Int, Int)] =
    if (unit.flying) ranked
    else ranked.filter { case (tx, ty) => With.paths.groundPathExists(unit.tile, Tile(tx, ty)) }

  private val roamRng = new scala.util.Random()

  /** Random walkable tiles across the map, one pick's worth: the sweep
    * table below ranks them, so sampling stays dumb and fair. */
  private def sampleRoamTiles(count: Int): Seq[Tile] = {
    val w = With.mapTileWidth
    val h = With.mapTileHeight
    (0 until count).view
      .map(_ => Tile(roamRng.nextInt(w), roamRng.nextInt(h)))
      .filter(t => t.valid && t.walkable).toSeq
  }

  /** Free-region fallback (thin seam over the pure pick): someone
    * else's ground with a live road to it - a free (neutral) region
    * first, any other region if none is free. Only fires when fifty
    * samples found no road at all, so the sweep never stands on an
    * empty pool. */
  private def freeRegionCenter(unit: FriendlyUnitInfo): Option[Pixel] = {
    val mine = unit.tile.zone
    val zones = With.geography.zones.view.filter(_.tiles.exists(_.walkable)).map(z =>
      SearchSpots.RegionHeart(
        z.heart.center.x.toDouble,
        z.heart.center.y.toDouble,
        z.isOurs,
        z == mine,
        z.isNeutral)).toSeq
    SearchSpots.regionFallback(zones, unit.pixel.x, unit.pixel.y)
      .map { case (x, y) => Pixel(x.toInt, y.toInt).walkablePixel }
      .filter(p => unit.hasLivePathTo(p))
  }

  /** Roam fallback: halves sweep different corners.
   * Sample fifty random tiles and walk the sweep order: unexplored
   * reachable ground first, sixty-plus tiles out second, a free other
   * region when no sample found a road - re-picking nearby just
   * re-mills the same ground while real trails wait across the map
   * (owner order, Drag_v_LingsUpg endgame). The assigned-half-first
   * preference still splits the pack, and the live pathfinder still
   * takes the first spot it reaches, so a hull whose half is
   * unreachable converges on its mate's instead of the wall. Checked
   * tiles stay out, so arrival means coverage.
   */
  private def roamSpot(unit: FriendlyUnitInfo, ids: Seq[Int], blocked: Set[(Int, Int)]): Option[(Pixel, String)] = {
    val sampled = sampleRoamTiles(roamSamples).filterNot(t => blocked.contains((t.x, t.y)))
    val spots = sampled.map(t => SearchSpots.SweepSpot(
      t.x,
      t.y,
      t.explored,
      unit.pixelDistanceCenter(t.center) * Maff.inv32,
      unit.flying || With.paths.groundPathExists(unit.tile, t)))
    val ordered = SearchSpots.sweep(spots, SearchSpots.sweepDistantTiles)
    val pool = SearchSpots.assign(ids, ordered.map(s => (s.x, s.y)))
    val candidates = SearchSpots.preference(pool.get(unit.id), ordered.map(s => (s.x, s.y)))
    candidates.collectFirst { case (x, y) if unit.hasLivePathTo(Tile(x, y).center) => (Tile(x, y).center, "roam") }
      .orElse(freeRegionCenter(unit).map(p => (p, "roam")))
  }
}
