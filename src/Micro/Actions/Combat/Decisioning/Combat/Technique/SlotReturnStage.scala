package Micro.Actions.Combat.Decisioning.Combat.Technique

import Lifecycle.With
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ApproachEnemyFormation, DressSnapshot}
import Micro.Actions.UnitControl
import Micro.Agency.{Commander, UnitIntentionReason}
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SuicideMission
import Utilities.DispatchBand

/**
 * Slot return (owner order, 15Drag_v_16Drag): a cooling dragoon with a
 * live non-masonry duel walks its formation slot home instead of
 * dueling empty - an empty gun has no business starting a duel ahead
 * of the line. Runs in the Dodge phase behind the survival legs, so
 * only shells, unseen killers and statics outrank it; kite, dress,
 * duels and march all yield the frame. Retreats march home, scouts
 * keep their eyes, suicides keep their mission, scourge picks keep
 * their duel, ladder commits keep theirs.
 */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object SlotReturnStage extends BehaviorStage("SlotReturn", DispatchBand.Medium, UnitIntentionReason.Formation) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit) && unit.canMove

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Slot-return verdict (pure flags for the suite, owner order): a
   * dragoon that can move, cooling past the formation bar, with a live
   * non-masonry duel walks home - one predicate so every reader gates
   * on the same verdict instead of disagreeing frame by frame.
   */
  def shouldReturn(isDragoon: Boolean, canMove: Boolean, cooldownLeft: Int, hasLiveDuel: Boolean): Boolean =
    isDragoon && canMove && cooldownLeft >= DressSnapshot.formationCooldownFrames && hasLiveDuel

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    if (unit.agent.isScout || SuicideMission.assign(unit) || (unit.agent.commit && ! With.umsMode)) return UnitControl.Declined

    if (combat.shouldRetreat) return UnitControl.Declined

    if ( ! shouldReturn(
      Protoss.Dragoon(unit),
      unit.canMove,
      unit.cooldownLeft,
      combat.target.exists(t => t.alive && ! t.unitClass.isBuilding && ! Zerg.Scourge(t)))) return UnitControl.Declined

    ApproachEnemyFormation.crescentSlotFor(unit) match {
      case None => UnitControl.Declined
      case Some(slot) =>
        // Formation-owned feet: the drill freeze stands down for this
        // walk, like every slot walk - the slot is the plan.
        unit.agent.formationStep = true
        if (unit.pixelDistanceCenter(slot) <= 16.0) {
          Commander.hold(unit)
        } else {
          unit.agent.decision.set(slot)
          combat.maneuvers.move()
        }
        unit.agent.act("SlotReturn")

        UnitControl.Claimed
    }
  }
}
