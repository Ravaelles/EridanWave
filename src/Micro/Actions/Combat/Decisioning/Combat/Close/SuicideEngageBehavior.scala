package Micro.Actions.Combat.Decisioning.Combat.Close

import Lifecycle.With
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SuicideMission
import Micro.Actions.Combat.Decisioning.Combat.Shared.{NearestShot}
import Micro.Actions.Combat.Decisioning.Combat.Kernels.SuicideEngage
import Micro.Targeting.Target

/**
 * Suicide-attack behavior: a suicide unit idle past ten seconds without
 * a started attack charges - through the normal targeting ladder
 * (owner order, Steamhammer larva trade): Target.choose owns the
 * pick with every filter live (hatch chaff excluded, workers and
 * warriors ahead of masonry), this leg only supplies the force
 * when the safe rules never started a fight. Runs before the
 * generic idle rule (which needs a free shot to act); together they
 * escalate from safe to forced. Returns true when it attacked or
 * already chases the pick.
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

    // One target selection for every hull (owner order): the normal
    // Target ladder picks - chaff excluded, workers and warriors
    // ahead of masonry - never this leg's own nearest-foe guess,
    // which happily charged Larvae past the army.
    val enemy = Target.choose(unit)
    if ( ! SuicideEngage.shouldForceAttack(With.framesSince(unit.lastFrameStartingAttack), enemy.isDefined)) return false

    NearestShot.take(unit, "SuicideEngage", enemy.toSeq)
  }
}
