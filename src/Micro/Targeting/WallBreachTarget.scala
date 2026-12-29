package Micro.Targeting

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Micro.Actions.BehaviorContract

/**
 * Wall-breach targeting (was Combat.acquireTarget's inline block): no nav
 * path to the goal means the wall is the fight - smash the nearest
 * blocking building instead of bouncing off it. Fires only for grounded
 * warriors at a live goal, and yields to a visible reachable duel - a
 * flanker behind us still outranks masonry.
 *
 * UNWIRED (review note 2026-12-29): run() has no production
 * caller - kept with its suite as ported machinery pending an
 * owner wiring order; do not read the suite as live coverage.
 */
object WallBreachTarget extends BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)


  def run(unit: FriendlyUnitInfo): Unit = {
    // Dark Templars own their targets: the breach never claims the blade.
    if (Protoss.DarkTemplar(unit)) return
    // Outgunned line holds off the wall for the rest of the game.
    if (WallInBan.banned()) return

    if (unit.unitClass.isWarrior && ! unit.flying && ! unit.loaded && unit.tile.valid) {
      val goalBlocked = ! With.paths.groundPathExists(unit.tile, unit.agent.destinationNext().tile)
      val dueling = unit.agent.toAttack.exists(t =>
        t.visible && t.tile.valid && With.paths.groundPathExists(unit.tile, t.tile))
      if (goalBlocked && ! dueling) {
        Maff.minBy(With.units.enemy.view.filter(e =>
          e.unitClass.isBuilding
          && e.likelyStillThere
          && BreakTerranWallIn.wallPieceLegal(Terran.Barracks(e), TerranWallIn.blocked)
          && WallBreach.breaches(noGroundPath = true, unit.pixelDistanceEdge(e) * Maff.inv32)))(
          unit.pixelDistanceEdge(_)).foreach(b => { unit.agent.toAttack = Some(b); unit.agent.toAttackSource = "wall-breach" })
      }
    }
  }
}