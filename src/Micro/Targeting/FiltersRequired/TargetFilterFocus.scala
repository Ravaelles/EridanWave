package Micro.Targeting.FiltersRequired

import Lifecycle.With
import Micro.Actions.Combat.Decisionmaking.FightOrFlee
import Micro.Targeting.TargetFilter
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.FriendlyUnitGroup

object TargetFilterFocus extends TargetFilter {

  override def appliesTo(actor: FriendlyUnitInfo): Boolean = actor.targetsAssigned.isDefined

  def allowsBuilding(isBuilding: Boolean, isStaticDefense: Boolean, isSuicideMission: Boolean): Boolean =
    ! isBuilding || isStaticDefense || isSuicideMission

  def legal(actor: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    var output = false
    output ||= actor.agent.commit
    output ||= With.yolo.active
    output ||= ! actor.canMove
    output ||= actor.squad.exists(_.engagedUpon) && target.team.exists(_.engagingOn)
    output ||= actor.targetsAssigned.forall(_.contains(target))
    output ||= actor.squad.exists(canTargetAsRoadblock(_, target))
    output ||= (actor.inRangeToAttack(target)
      && actor.readyForAttackOrder(target)
      && allowsBuilding(
        isBuilding = target.unitClass.isBuilding,
        // Static defense always; anti-ground-only buildings (Creep
        // Colonies) only inside the point-blank radius - legality at
        // weapon range for colonies would outrun the 2-tile rule.
        isStaticDefense = target.unitClass.isStaticDefense
          || (target.unitClass.isAntiGroundDefense && actor.pixelDistanceEdge(target) <= Micro.Targeting.Target.pointBlankDefenseTiles * 32.0),
        // Wired (review fix): suicide-duty melee hulls may legally
        // pick buildings here - same seam Combat/FightOrFlee use.
        isSuicideMission = FightOrFlee.suicideVsBuilding(actor)))
    output
  }

  def canTargetAsRoadblock(group: FriendlyUnitGroup, target: UnitInfo): Boolean = {
    group.confidence11 < 0.2 && group.roadblocks.contains(target)
  }
}
