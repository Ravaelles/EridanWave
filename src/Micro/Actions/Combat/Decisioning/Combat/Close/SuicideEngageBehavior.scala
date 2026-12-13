package Micro.Actions.Combat.Decisioning.Combat.Close

import Lifecycle.With
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SuicideMission
import Micro.Actions.Combat.Decisioning.Combat.Shared.{NearestShot}
import Micro.Actions.Combat.Decisioning.Combat.Kernels.SuicideEngage

/**
 * Suicide-attack behavior: a suicide unit idle past ten seconds without
 * a started attack charges the nearest enemy, whatever it is and wherever
 * it stands. Runs before the generic idle rule (which needs a free shot
 * to act); together they escalate from safe to forced. Returns true when
 * it attacked or already chases the pick.
 */
object SuicideEngageBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.agent.shouldFight && ! unit.flying && unit.unitClass.isWarrior
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! SuicideMission.held(unit)) return false

    if ( ! unit.agent.shouldFight) return false

    // Charge live threats, not the nearest masonry: a suicide hull
    // that never found a duel walks at the army and the guns instead
    // of chewing the nearest Gateway past a firing Cannon. Ghosts
    // never charge (stale blips mill a one-shot hull); plausible
    // memories still count through the recall horizon.
    val foes = unit.matchups.enemies.filter(e => e.alive && e.likelyStillThere)
    val enemy = NearestShot.pickStaticFight(foes, unit.pixelDistanceEdge(_))
    if ( ! SuicideEngage.shouldForceAttack(With.framesSince(unit.lastFrameStartingAttack), enemy.isDefined)) return false

    NearestShot.take(unit, "SuicideEngage", enemy.toSeq)
  }
}
