package Micro.Actions.Combat.Decisioning.Combat.Retreat

import Lifecycle.With
import Mathematics.{Maff, Points}
import Mathematics.Points.Pixel
import Micro.Coordination.Pushing.TrafficPriorities
import Micro.Agency.{Commander, CommanderMove}
import Micro.Actions.UnitControl
import Micro.Actions.Combat.Decisioning.Kiting.KiteEscape
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SquadState
import Utilities.?

/**
 * Run away from the enemy (owner order, 4+3Zeal): the shared escape
 * legs for every small-scale retreat - KiteAway runs its verdict
 * through these, and ZealotSmallScaleRetreat runs its regroup through
 * the same feet. One escape, many verdicts: the verdicts decide
 * whether, these legs walk how far and where. The walk clears the
 * contact to regroup range, then the line re-dresses through its own
 * legs - no slots, no terminus, just distance from the mob.
 * Behavior, so the contract suite pins its shape.
 */
object RunAwayFromEnemy extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && unit.unitClass.melee
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && unit.unitClass.melee
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Regroup range, in tiles past the mobbed blade's own reach: far
   * enough to break the surround, close enough to re-engage with the
   * pack - the line trades the next grind, never the map. */
  val regroupRangeTiles: Double = 2.0

  /**
   * Regroup walk (owner order): the walk target is the pack side, not
   * the foe side - away from the mob back toward the nearest live
   * mate, so the retreat regroups instead of routing. Arrival is the
   * engine's deadband, like every march leg; a lone blade with no
   * mates walks straight off the nearest mobber instead.
   */
  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! appliesToUnit(unit)) return false

    val mob = mobCentroid(unit).getOrElse(return false)
    val anchor = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    // Walk away from the mob toward the pack: the regroup direction is
    // the line from the mob through us extended past pack range - the
    // hull breaks the surround onto its own line, never into the map.
    val awayPx = math.max(
      regroupRangeTiles * 32.0 + unit.pixelDistanceCenter(mob) - unit.pixelDistanceCenter(anchor),
      0.0)
    val goal = unit.pixel.project(anchor, awayPx.toInt).walkablePixel
    unit.agent.act("ZealotRetreat")
    unit.agent.forceTo(goal)
    Commander.move(unit)
    unit.unready
  }

  /** Mob centroid (thin game seam): the middle of the live enemies on
   * this blade - the retreat walks off it, whatever the verdict was. */
  private def mobCentroid(unit: FriendlyUnitInfo): Option[Pixel] = {
    val mob = unit.matchups.threats.view.filter(t =>
      t.alive && t.likelyStillThere && t.unitClass.isWarrior &&
        t.canAttack(unit)).map(_.pixel).toSeq
    if (mob.isEmpty) None else Some(Maff.centroid(mob))
  }
}
