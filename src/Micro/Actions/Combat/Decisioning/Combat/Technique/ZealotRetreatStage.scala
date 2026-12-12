package Micro.Actions.Combat.Decisioning.Combat.Technique

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat, EngageAdvance}
import Micro.Agency.UnitIntentionReason
import Micro.Actions.Combat.Decisioning.Combat.Retreat.RunAwayFromEnemy
import Micro.Actions.Combat.Decisioning.Kiting.ZealotSmallScaleRetreat
import Micro.Actions.UnitControl
import Lifecycle.With
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.{DispatchBand}

/**
 * Small-scale retreat (owner order, 4+3Zeal): a zealot dueling two or
 * more live Protoss enemies whose guns reach it steps off the grind
 * to regroup, so the line trades the next grind two-on-one instead
 * of donating one-on-two. Runs in Close before CloseDuelStage: the
 * retreat owns the mobbed frame, never the charge. BehaviorStage like
 * every other leg, so the contract suite pins its shape (pure verdict
 * in ZealotSmallScaleRetreat, feet in RunAwayFromEnemy).
 */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object ZealotRetreatStage extends BehaviorStage("ZealotRetreat", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && Protoss.Zealot(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    // Retreating hulls never re-route (FightRules owns whether): a hull
    // the march already walks home stays home, the duel never overrides.
    if (combat.shouldRetreat) return UnitControl.Declined

    val mobbed = unit.matchups.threats.count(t =>
      t.alive && t.likelyStillThere && t.unitClass.isWarrior && t.canAttack(unit))
    if ( ! ZealotSmallScaleRetreat.shouldRetreat(
      Protoss.Zealot(unit),
      With.enemies.exists(_.isProtoss),
      mobbed,
      unit.cooldownLeft)) return UnitControl.Declined

    RunAwayFromEnemy.run(unit)
    UnitControl.claimedIf( ! unit.ready)
  }
}
