package Micro.Actions.Combat.Decisioning.Combat.Close

import Micro.Actions.Combat.Decisioning.Combat.Retreat.PotshotBehavior

import Debugging.Visualizations.Forces
import Micro.Coordination.Pushing.TrafficPriorities
import Micro.Heuristics.Potential
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Time.Forever
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyDiscipline, AttackIfReadyBehavior}
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.EngagePipeline

/**
 * Scavenge behavior (was the Scavenge branch of CombatEngagement.engage):
 * opportunistic sniping from safety. Potshots when the order lands, else
 * lurks toward the target while hard-avoiding threat range by attack time.
 */
object ScavengeBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = true
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! PotshotBehavior.run(unit, combat)) {
      snipe(unit, combat)
    }

    true
  }

  private def snipe(unit: FriendlyUnitInfo, combat: Combat): Unit = {
    val framesSafe      = unit.matchups.threatSoonest.map(_.framesToLaunchAttack(unit)).getOrElse(Forever())
    val framesToAttack  = combat.target.map(unit.framesToLaunchAttack).getOrElse(0)
    if (framesToAttack >= framesSafe || ! AttackIfReadyBehavior.run(unit, combat)) {
      // Loaded volley owns the frame: lurking past a hittable shot
      // donates the volley for an edge that never outruns the guns.
      // Same rule as the dance, the charge and the terminal - one
      // verdict, shared. One-touch hulls never plant with the rest.
      if (VolleyDiscipline.shouldVolley(retreating = false, unit.cooldownLeft, unit.matchups.targetsInRange.nonEmpty) &&
        ! EngagePipeline.oneTouchVeto(unit, combat.target)) {
        unit.agent.act("Snipe")
        Micro.Agency.Commander.hold(unit)

        return
      }

      lurk(unit, combat, framesToAttack)
    } else unit.agent.act("Snipe")
  }

  private def lurk(unit: FriendlyUnitInfo, combat: Combat, framesToAttack: Int): Unit = {
    unit.agent.act("Lurk")
    unit.agent.escalatePriority(TrafficPriorities.Bump) // Stronger than attackers, less than full retreaters
    combat.maneuvers.applyForce(Forces.target,   Potential.towardsTarget(unit))
    combat.maneuvers.applyForce(Forces.threat,   Potential.hardAvoidThreatRange(unit, Math.max(unit.topSpeed * framesToAttack, 64.0)))
    combat.maneuvers.applyForce(Forces.leaving,  Potential.towards(unit, unit.agent.safety) * combat.ground10)
    combat.maneuvers.moveForcefully()
  }
}
