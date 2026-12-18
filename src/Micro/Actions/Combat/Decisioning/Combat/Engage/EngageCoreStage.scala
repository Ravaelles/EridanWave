package Micro.Actions.Combat.Decisioning.Combat.Engage

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Shared.EngageCore
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.DispatchBand

/**
 * Engage core stage (minimal-core phase 2, owner order): the
 * one engage decision - shoot a loaded victim in reach, chase
 * a distant or fleeing one, kite a cooling ranged hull -
 * sitting in the Shoot, Kite and Close slots of the phase
 * table. The deleted-from-the-table stages (Aim, DragoonStand,
 * ContainFire, Volley, KiteDuel, Close, ForcedAttack) keep
 * their files until the phase-5 cleanup; their gates no longer
 * own frames. Legs name themselves (EngageCore / KiteAway), so
 * the stage name never stamps.
 */
private[Decisioning] object EngageCoreStage extends BehaviorStage("EngageCore", DispatchBand.Medium, UnitIntentionReason.Duel) {

  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = EngageCore.appliesToUnit(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override protected def reportStageName: Boolean = false

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
    if (EngageCore.run(unit, combat)) UnitControl.Claimed else UnitControl.Declined
}
