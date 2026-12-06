package Micro.Actions.Combat.Decisioning.Combat.Technique

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Shared.AlwaysAttackInRange
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.DispatchBand
import Utilities.?

/**
 * Always-attack victims outrank retreat: grounded anti-air shoots
 * Scourge, Carriers and the rest on sight - even while retreating.
 * A shot in range never waits for the duel to start or the retreat
 * to finish; the ladder picks, the gun fires, the frame ends here.
 * Grounded warriors: the sky and the helpless never reach for a gun.
 */
private[Decisioning] object AlwaysAttackStage extends BehaviorStage("AlwaysAttack", DispatchBand.High, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
    UnitControl.claimedIf(AlwaysAttackInRange.run(unit, combat.shouldRetreat, advance))
}
