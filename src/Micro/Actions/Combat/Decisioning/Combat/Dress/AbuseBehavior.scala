package Micro.Actions.Combat.Decisioning.Combat.Dress

import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.UnitFilters.IsWarrior
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold, AttackIfReadyBehavior}
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.EngagePipeline
import Micro.Actions.Combat.Decisioning.Combat.Kernels.AbuseSpacing

/**
 * Abuse behavior (was CombatEngagement.abuse): outranged units keep a
 * minimum space from the deepest threat and retreat from anything closing
 * on them, then chase at the ideal forward distance. Returns true always;
 * it positions rather than decides.
 */
object AbuseBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && unit.canMove
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    // Loaded guns shoot first (owner order): a loaded hittable gun never
    // walks - the poke below owns cooling feet, the volley owns loaded
    // ones. Retreating hulls keep the fallback potshot. Without this the
    // spacing retreat below fires never, and the won trade dies loading -
    // the same volley-first the dead slide terminal used to own. One-touch
    // hulls never plant (shared veto with the duel snapshot and the
    // volley stage): a dying hull kites instead of donating the trade.
    // Permission runs through the single gate (rule 11).
    if (VolleyHold.isAllowedToVolley(
      retreating = combat.shouldRetreat,
      cooldownLeft = unit.cooldownLeft,
      designatedInRange = unit.matchups.targetsInRange.nonEmpty &&
        combat.target.exists(t => VolleyHold.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t))),
      oneTouchVeto = EngagePipeline.oneTouchVeto(unit, combat.target),
      marginHold = combat.marginHold,
      crowdedHold = combat.crowdedHold)) {
      if (AttackIfReadyBehavior.run(unit, combat)) return true

      Commander.hold(unit)

      return true
    }

    val minimumSpace = minimumSpaceFor(unit, combat)
    // Live threats only: a remembered ghost at a stale pixel must not
    // back an outranged hull off ground it owns.
    val deepThreat = unit.matchups.threatDeepest.filter(_.likelyStillThere)

    if (deepThreat.exists(_.pixelsToGetInRange(unit) < minimumSpace)) {
      Retreat(unit)
    }
    if ( ! AttackIfReadyBehavior.run(unit, combat) && deepThreat.exists(a => a.presumptiveTarget.contains(unit) || a.speedApproaching(unit) > 0)) {
      Retreat(unit)
    }
    if (combat.idealDistanceForward > 0) {
      combat.maneuvers.chase()
    }
    combat.maneuvers.charge()
    unit.unready
  }

  private def minimumSpaceFor(unit: FriendlyUnitInfo, combat: Combat): Double = {
    var space = baseSpace(unit)

    if (combat.target.map(unit.readyForAttackOrder).getOrElse(unit.readyForAttackOrder)) {
      space = AbuseSpacing.capForTarget(
        targetReady = true,
        rangeOrMaxPx = combat.target.map(unit.pixelRangeAgainst).getOrElse(unit.pixelRangeMax),
        current = space)
    }

    space
  }

  private def baseSpace(unit: FriendlyUnitInfo): Double = {
    var minimumSpace = AbuseSpacing.basePixels
    unit.matchups.threatDeepest.foreach(t => {
      minimumSpace = AbuseSpacing.widenForWarrior(
        IsWarrior(t),
        t.presumptiveTarget.contains(unit),
        t.topSpeed > unit.topSpeed,
        minimumSpace)
      minimumSpace = AbuseSpacing.clampForRange(
        unit.canAttack(t),
        unit.pixelRangeAgainst(t) - t.pixelRangeAgainst(unit),
        minimumSpace)
    })

    minimumSpace
  }
}
