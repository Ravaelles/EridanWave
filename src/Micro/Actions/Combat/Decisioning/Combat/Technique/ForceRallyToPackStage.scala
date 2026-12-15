package Micro.Actions.Combat.Decisioning.Combat.Technique

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Dress.ForceRallyToPackBehavior
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.DispatchBand

/**
 * Force-rally (second claim, owner order, Crona scatter): past eight
 * tiles from the pack centroid with fewer than two warrior mates
 * inside four tiles the hull walks the centroid - right after
 * survival and retreat, before every attack. The behavior gates who
 * and how below; this only orders it second.
 */
private[Decisioning] object ForceRallyToPackStage extends BehaviorStage("ForceRally", DispatchBand.High, UnitIntentionReason.Formation) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.LineArmy
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    Micro.Actions.UnitSubsets.LineArmy.contains(unit.unitClass) && ! unit.loaded

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
    UnitControl.claimedIf(ForceRallyToPackBehavior.run(unit, combat))
}
