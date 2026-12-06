package Micro.Actions.Combat.Decisioning.Combat.Technique

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.Combat.Decisioning.Combat.Shared.{AlwaysAttackInRange, ContainFireBehavior}
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.DispatchBand
import Utilities.?

/**
 * A covering rearguard shoots victims of opportunity and holds the
 * line while the cluster withdraws instead of turning with it. With
 * nothing to shoot it falls through and retreats with everyone.
 * Any hull the squad covers: the squad owns who holds the line.
 */
private[Decisioning] object RearguardStage extends BehaviorStage("Rearguard", DispatchBand.Medium, UnitIntentionReason.Formation) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
    UnitControl.claimedIf(unit.squad.exists(_.coversRetreat(unit.id)) && (AlwaysAttackInRange.run(unit, willRetreat = true, advance = false) || ContainFireBehavior.run(unit)))
}
