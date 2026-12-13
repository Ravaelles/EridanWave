package Micro.Actions.Combat.Decisioning.Combat.Technique

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Tactics.Brawl
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Tactic.Squads.MarchOrders
import Utilities.DispatchBand
import Utilities.?

/**
 * Brawl claims only allowed brawls: melee hulls that can move trade
 * blows instead of glitching on re-targets. Ranged hulls never
 * reach for it; the duel below owns their fight.
 */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object BrawlStage extends BehaviorStage("Brawl", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && (unit.is(Zerg.Zergling) || unit.unitClass.melee)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    // An outlier never brawls alone (owner order): far ahead fighting
    // while the pack's heart is clean it rejoins the centroid through
    // the terminal below - trading solo donates the hull either way.
    // Arrival hands back with the rally legs (same vote, same band):
    // an arrived hull brawls with its pack instead of standing down.
    UnitControl.claimedIf(combat.shouldEngage && advance &&
      ! Tactic.Squads.MarchOrders.outlierNeedsRally(unit) &&
      Brawl.allowed(unit) && Brawl(unit))
  }
}
