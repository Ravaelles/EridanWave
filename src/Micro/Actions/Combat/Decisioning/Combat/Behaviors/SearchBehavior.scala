package Micro.Actions.Combat.Decisioning

import Lifecycle.With
import Debugging.Probe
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
object SearchBehavior {

  /** Roam sampling stride, in tiles: fixed coarse grid, deterministic.
    * Sight diameter covers the gaps, so the sweep cannot miss a hull
    * standing between samples. */
  val roamStrideTiles: Int = 8

  /** Candidate pool cap: ranked spots past this never assign - the
    * pack checks the hottest trails, not the archive. */
  val spotPoolLimit: Int = 6

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! With.umsMode) return false

    if ( ! unit.unitClass.isWarrior || Protoss.Reaver(unit)) return false

    if ( ! unit.canMove || unit.loaded) return false

    // Visible contact belongs to the duel, fresh memories to the hunt.
    if (With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior)) return false

    if (HuntBehavior.huntables(unit).exists(t =>
      HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding))) return false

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
