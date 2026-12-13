package Micro.Actions.Combat.Decisioning.Combat.Engage

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.Combat.Decisioning.Combat.Close.{ScavengeBehavior}
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.{DispatchBand}

@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object ScavengeDuelStage extends BehaviorStage("Scavenge", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull the technique assigns: the scavenger check lives in the
  // technique vote, the gate only runs what it is given.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    if ( ! combat.techniqueIs(Scavenge)) UnitControl.Declined else { ScavengeBehavior.run(unit, combat); UnitControl.Claimed }
  }
}
