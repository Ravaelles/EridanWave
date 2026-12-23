package Micro.Targeting.FiltersRequired

import Lifecycle.With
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
        // Static defense or anti-ground defense (Creep Colonies included):
        // the point-blank class set, so assigned squads may be ordered
        // onto the building beside them instead of only past it.
        isStaticDefense = target.unitClass.isStaticDefense || target.unitClass.isAntiGroundDefense,
        isSuicideMission = false))
    output
  }

  def canTargetAsRoadblock(group: FriendlyUnitGroup, target: UnitInfo): Boolean = {
    group.confidence11 < 0.2 && group.roadblocks.contains(target)
  }
}
