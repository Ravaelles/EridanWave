package Micro.Actions.Combat.Decisioning.Combat.Engage

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Dress.DressSnapshot
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ApproachEnemyFormation}
import Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.{DispatchBand}

/**
 * Blind mop-up (second claim): a warrior with fight consensus but
 * no useful target walks the nearest remembered hittable enemy down -
 * with no live enemy in sight the timeout is the only alternative.
 * Gated on zero visible enemy warriors inside the behavior: any live
 * contact owns the frame through the duel and the formation, never a
 * ghost hunt. Unit contract beside the behavior; the map, the target
 * and the verdict gate below.
 */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object HuntStage extends BehaviorStage("Hunt", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = HuntBehavior.appliesToUnit(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = HuntBehavior.appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    // The dressed line owns outranged frames: hunting a ghost the line
    // holds against only walks it out of formation. Visible prey and
    // contacts belong to the duel and the hunt below untouched.
    // The roam latch rides through distant sighting blips (one holder
    // with the Walk roam below), local contact releases it.
    if (DressSnapshot.eligible(unit, combat)) UnitControl.Declined
    else UnitControl.claimedIf(HuntBehavior.run(unit, HuntBehavior.roamHeld(unit)))
  }
}
