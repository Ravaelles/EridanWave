package Micro.Actions.Combat.Decisioning.Combat.Technique

import Lifecycle.With
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.Combat.Decisioning.Combat.Retreat.PotshotBehavior
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Tactic.Squads.Decisions.{RetreatVerdict}
import Utilities.DispatchBand
import Utilities.?

/** Retreat potshot: Fallback shoots while leaving. */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object PotshotStage extends BehaviorStage("Potshot", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull the Fallback picks: the pick below owns the gun check,
  // and the stage claims the cadence even with no shot to fire.
  // A held retreat shoots through every leaving technique, not just
  // Fallback: an Abuse dragoon walking home carries its gun in silence
  // otherwise (ZealDrag mirror: hundreds of loaded frames, no shot).
  // The verdict owns the retreat, never the technique - a unit that
  // is not leaving keeps its duel below.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    UnitControl.claimedIf(leavesWithGun(combat) && PotshotBehavior.run(unit, combat))
  }

  private def leavesWithGun(combat: Combat): Boolean =
    combat.technique == Fallback ||
      (RetreatVerdict.heldArmy(With.frame) &&
        (combat.technique == Fight || combat.technique == Abuse))
}
