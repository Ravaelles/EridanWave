package Micro.Actions.Combat.Decisioning.Combat.Search

import Lifecycle.With
import Debugging.Probe
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Agency.Commander
import Micro.Targeting.SearchSpots
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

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
object SearchBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && ! Protoss.Reaver(unit) && unit.canMove && ! unit.loaded
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && ! Protoss.Reaver(unit) && unit.canMove && ! unit.loaded
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Roam sampling stride, in tiles: fixed coarse grid, deterministic.
    * Sight diameter covers the gaps, so the sweep cannot miss a hull
    * standing between samples. */
  val roamStrideTiles: Int = 8

  /** Candidate pool cap: ranked spots past this never assign - the
    * pack checks the hottest trails, not the archive. */
  val spotPoolLimit: Int = 6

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
   * Unclaimed-frame mop-up ownership (pure flags for the suite): reaching
   * WalkStage means the duel declined, whatever the technique - a blind
   * pack with only stale history roams instead of milling at the march
   * terminus until the clock runs out (Drag_v_LingsUpg: k19/l1 timeout,
   * 4300 blind frames milling while AdvanceGate flip-flopped rally/march
   * and held hulls at the centroid). The dress keeps forming lines and
   * the retreat keeps withdrawals; the hunt keeps fresh trails (latched
   * above). Lone behavior is bit-identical: run() gates on the same
   * inputs, so only packs change hands - from the march mill to the
   * search.
   */
  def shouldSearchOnUnclaimed(
    dressHeld: Boolean,
    retreatHeld: Boolean,
    umsMode: Boolean,
    isWarrior: Boolean,
    isReaver: Boolean,
    canMove: Boolean,
    hasVisibleEnemies: Boolean,
    lone: Boolean,
    visibleStaticCovers: Boolean,
    freshExists: Boolean,
    hasHistory: Boolean): Boolean =
    ! dressHeld && ! retreatHeld && shouldSearch(
      umsMode,
      isWarrior,
      isReaver,
      canMove,
      hasVisibleEnemies,
      lone,
      visibleStaticCovers,
      freshExists,
      hasHistory)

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
    if ( ! shouldSearch(
      With.umsMode,
      unit.unitClass.isWarrior,
      Protoss.Reaver(unit),
      unit.canMove && ! unit.loaded,
      With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
      lone,
      visibleStatic,
      HuntBehavior.huntables(unit).exists(t =>
        HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding)),
      With.units.everEnemy.nonEmpty)) return false

    pickSpot(unit) match {
      case None => false
      case Some((pixel, where)) =>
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

    // Lone walk-down (owner order, Drag_v_LingsUpg): a hull with no pack
    // walks a visible mobile foe it cannot yet hit straight down - the
    // ranked memories drop currently-visible foes as checked, so the
    // memory trail alone would walk past the live kill. Duel range owns
    // the shot once in reach; statics stay with the static doctrine.
    if (isLone(unit)) {
      Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.visible && e.unitClass.isWarrior && ! e.unitClass.isStaticDefense &&
          unit.canAttack(e) && unit.pixelsToGetInRange(e) > 0))(
        unit.pixelDistanceEdge(_)).foreach(foe =>
        return Some((foe.pixel, "foe")))
    }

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
