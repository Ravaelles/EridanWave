package Micro.Actions.Combat.Decisioning.Combat.Shoot

import Micro.Agency.Commander
import Micro.Targeting.FiltersSituational.TargetFilterVisibleInRange
import Micro.Targeting.Target
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Micro.Actions.Combat.Decisioning.Combat.Combat

/**
 * Aim behavior (was CombatEngagement.aim): picks a visible in-range target
 * and issues attack plus hold. Returns the unit's readiness either way so
 * callers keep their cadence.
 */
object AimBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = unit.ready
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if (unit.ready) {
      // One order per frame: attack the pick, or hold with no pick -
      // never both. The old attack-plus-hold pair always sacrificed one
      // side (direct mode held, capture mode attacked) and named the
      // loser in the ledger every frame.
      if (Target.choose(unit, TargetFilterVisibleInRange).isDefined) Commander.attack(unit)
      else Commander.hold(unit)
    }
    unit.unready
  }
}
