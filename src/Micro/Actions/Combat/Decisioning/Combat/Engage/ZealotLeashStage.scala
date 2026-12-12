package Micro.Actions.Combat.Decisioning.Combat.Engage

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ZealotLeashBehavior}
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.{DispatchBand}

/**
 * Zealot leash (fourth claim): a Zealot never operates past 5.5 tiles
 * from our Dragoons - a lone charge into their guns while ours fall
 * back is a donation, not pressure. Only blades; scouts, committed
 * rushers, suicides and yolo pushes keep their explicit orders, and
 * with no Dragoons mustered there is nothing to leash to.
 */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object ZealotLeashStage extends BehaviorStage("ZealotLeash", DispatchBand.Medium, UnitIntentionReason.Formation) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    UnitControl.claimedIf(ZealotLeashBehavior.run(unit, combat))
  }
}
