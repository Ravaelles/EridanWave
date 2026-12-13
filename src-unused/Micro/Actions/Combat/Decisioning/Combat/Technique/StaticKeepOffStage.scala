package Micro.Actions.Combat.Decisioning.Combat.Technique

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Skirmish.{HandleEnemyCombatBuildings}
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.DispatchBand
import Utilities.?

/**
 * Siege shells outrank everything below: a detected ground unit that
 * does not want the tank battle steps past the shell line before any
 * march, duel or retreat plan runs. Runs before the Fallback potshot
 * on purpose - a sleeping hull claims the potshot without firing and
 * would otherwise pose inside the shells instead of leaving them.
 * The two static keep-offs live one home below
 * (HandleEnemyCombatBuildings), the duel and the retreat below them.
 * Mobile ground hulls: the formation below walks Reavers and
 * detectors through their own disciplines.
 */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object StaticKeepOffStage extends BehaviorStage("StaticKeepOff", DispatchBand.High, UnitIntentionReason.Dodge) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.canMove && ! Protoss.Reaver(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    UnitControl.claimedIf(HandleEnemyCombatBuildings.run(unit, combat, advance))
  }
}
