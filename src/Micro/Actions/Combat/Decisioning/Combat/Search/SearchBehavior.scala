package Micro.Actions.Combat.Decisioning.Combat.Search

import Lifecycle.{PerGame, With}
import Debugging.Probe
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold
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
    * re-picking every frame. */
  private val searchSpots = mutable.HashMap[Int, (Pixel, Int)]()

  override def reset(): Unit = searchSpots.clear()

  /** Roam sampling stride, in tiles: fixed coarse grid, deterministic.
    * Sight diameter covers the gaps, so the sweep cannot miss a hull
    * standing between samples. */
  val roamStrideTiles: Int = 8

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
   * Loaded hold (pure flags for the suite, owner order, 1Drag_v_1Zeal
   * target flicker): the duel drops its pick for a few frames while a
   * loaded gun still bears on a hittable enemy - HoldPosition
   * auto-fires in range, attack-moving at the walk-down walks past
   * the shot. One question, one answer: the volley verdict owns the
   * frame, never the feet below it.
   */
  def holdsLoadedVolley(cooldownLeft: Int, hasHittableInReach: Boolean): Boolean =
    VolleyHold.shouldVolley(retreating = false, cooldownLeft, hasHittableInReach)

  /**
   * Mop-up ownership (pure flags for the suite, mirrors HuntBehavior):
   * endgame search owns the frame only with contact history (a forming
   * pack with nothing ever seen dresses out instead of roaming blind),
   * and a lone hull may walk a visible foe down (no line to protect -
   * the vanguard veto below exists so a pack never trickles out; a
   * hull with no pack has no vanguard). Visible statics still pin a
   * lone hull: guns own their reach, the search walks mobile hiders.
   * Fresh memories belong to the hunt - which only runs blind, so a
   * fresh memory next to a visible foe does not pin the search while
   * the hunt stands the frame down.
   */
  def shouldSearch(
    umsMode: Boolean,
    isWarrior: Boolean,
    isReaver: Boolean,
    canMove: Boolean,
    hasVisibleEnemies: Boolean,
    loneVsVisible: Boolean,
    visibleStaticCovers: Boolean,
    freshExists: Boolean,
    hasHistory: Boolean): Boolean =
    umsMode && isWarrior && ! isReaver && canMove && hasHistory &&
      (! freshExists || hasVisibleEnemies) &&
      (! hasVisibleEnemies || (loneVsVisible && ! visibleStaticCovers))

  /**
   * Lone hull (thin game read over the squad): no other living warrior
   * beside it - squadless counts as lone. One predicate for the visible
   * rule below and the unclaimed-frame mop-up in WalkStage, so the gate
   * and the legs never disagree about who has no pack.
   */
  def isLone(unit: FriendlyUnitInfo): Boolean =
    ! unit.squad.exists(squad => squad.units.exists(o => o.id != unit.id && o.alive && o.unitClass.isWarrior))

  def run(unit: FriendlyUnitInfo): Boolean = {
    // Lone hulls read the pack rules for no one: the visible-far veto
    // below protects a forming line's vanguard, but a hull with no
    // line has no vanguard to walk out - it walks its foe down.
    // Visible statics still pin it: guns own their reach.
    // All gates live in shouldSearch beside the suite - run only feeds it.
    val lone = SearchBehavior.isLone(unit)
    val visibleStatic = With.units.enemy.exists(e =>
      e.alive && e.visible && e.unitClass.isStaticDefense && e.canAttack(unit))
    val gate = shouldSearch(
      With.umsMode,
      unit.unitClass.isWarrior,
      Protoss.Reaver(unit),
      unit.canMove && ! unit.loaded,
      With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
      lone,
      visibleStatic,
      HuntBehavior.huntables(unit).exists(t =>
        HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding)),
      With.units.everEnemy.nonEmpty)
    // Loaded hold (owner order, 1Drag_v_1Zeal target flicker): the duel
    // drops its pick for a few frames while a loaded gun still bears on
    // a hittable enemy - HoldPosition auto-fires in range, attack-moving
    // at the walk-down walks past the shot. Geometric read, never the
    // grid alone: a blip past the epsilon must walk, never park.
    val hittableInReach = unit.matchups.targetsInRange.exists(t =>
      unit.inRangeToAttack(t) && VolleyHold.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))
    if (SearchBehavior.holdsLoadedVolley(unit.cooldownLeft, hittableInReach)) {
      unit.agent.act("SearchHold")
      Commander.hold(unit)

      return true
    }
    // Latched search (owner order, ZDLings Walk/Search flap): once the
    // search owns a frame it holds its spot through sight and freshness
    // flicker - re-picking every frame trades the march between the
    // vicinity and a fresh spot and neither arrives. Releases to any
    // live sighting (the duel or the fresh pick owns it), on arrival,
    // and when the hold outlives its window. State rides the object,
    // reset per game. Only visible enemies release: sensed-but-unseen
    // foes are declined by the duel, so the walk-down holds them.
    searchSpots.get(unit.id).foreach { case (pixel, frame) =>
      if (releaseSearch(
        hasVisibleEnemies = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
        arrived = unit.pixelDistanceCenter(pixel) <= searchArriveTiles * 32.0,
        heldFrames = With.frame - frame)) searchSpots.remove(unit.id)
    }
    val held = searchSpots.contains(unit.id)
    if ( ! gate && ! held) return false

    val spot = if (held) searchSpots.get(unit.id).map { case (pixel, _) => (pixel, "held") }
      else pickSpot(unit)
    spot match {
      case None =>
        searchSpots.remove(unit.id)

        false
      case Some((pixel, where)) =>
        if ( ! held) searchSpots(unit.id) = (pixel, With.frame)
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
    val visibleFoes = With.units.enemy.view.filter(e =>
      e.alive && e.visible && unit.canAttack(e) && ! e.unitClass.isWorker &&
        ! (e.unitClass.isCombatBuilding && e.unitClass.attacksGround))
    Maff.minBy(visibleFoes)(unit.pixelDistanceEdge(_))
      .filter(foe => walkdownReachable(unit.flying, With.paths.groundPathExists(unit.tile, foe.tile)))
      .orElse(Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && unit.canAttack(e) && ! e.unitClass.isWorker &&
          ! (e.unitClass.isCombatBuilding && e.unitClass.attacksGround) &&
          walkdownable(e.likelyStillThere)))(unit.pixelDistanceEdge(_))
        .filter(foe => walkdownReachable(unit.flying, With.paths.groundPathExists(unit.tile, foe.tile))))
      .foreach(foe => return Some((foe.pixel, "foe")))

    val spots = enemySpots()
    val ranked = SearchSpots.rank(spots, seenByUs(spots), With.frame)
    val assigned = SearchSpots.assign(ids, reachable(unit, ranked))
    assigned.get(unit.id).map { case (tx, ty) => (Tile(tx, ty).center, "foe") }
      .orElse(roamSpot(unit, ids))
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

  /** Roam fallback: stalest walkable ground, halves sweep different corners. */
  private def roamSpot(unit: FriendlyUnitInfo, ids: Seq[Int]): Option[(Pixel, String)] = {
    var samples = Vector.newBuilder[(Int, Int, Int)]
    var tx = 0
    while (tx < With.mapTileWidth) {
      var ty = 0
      while (ty < With.mapTileHeight) {
        val tile = Tile(tx, ty)
        if (tile.valid && tile.walkable && (unit.flying || With.paths.groundPathExists(unit.tile, tile)))
          samples += ((tx, ty, With.grids.lastSeen.framesSince(tile)))
        ty += roamStrideTiles
      }
      tx += roamStrideTiles
    }
    val ranked = SearchSpots.roam(samples.result())
    SearchSpots.assign(ids, ranked).get(unit.id).map { case (x, y) => (Tile(x, y).center, "roam") }
  }
}
