package Micro.Actions.Combat.Decisioning.Combat.Engage

import Lifecycle.With
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat, EngageAdvance}
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.{DispatchBand}
import Debugging.{Probe}

/**
 * Close (owner order, FightFlow CLOSE): with the line dressed and no
 * kite owned, a duel worth billing closes - chase, break or charge
 * through the shared maneuvers. The worth veto binds here absolutely:
 * charging outnumbered donates the hull, and the kite above already
 * owns every withdrawal. A retreating hull never closes; its frame
 * belongs to the march home through the retreat verdict below.
 */
private[Decisioning] object CloseDuelStage extends BehaviorStage("Close", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull may close: the gate below decides, never the kind.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    val (open, why) = DuelGate.closeGate(unit, combat)
    // Mid-grind hold (owner order, 4+3Zeal): the pack attacked inside
    // thirty frames, so Close never replans a duel that already shoots
    // - re-planning churns orders (Approach/Chase flap) while the foe
    // answers, instead of walking the victim down. Same window as the
    // idle blade's pack read; retreats still yield through the verdict.
    // Single hulls never read it (owner order, 1DragWounded 1v1): a lone
    // blade duels whenever the gate opens it - the pack cannot have
    // attacked, and standing its duel down strands the 1v1.
    val mateCount = unit.squad.map(_.units.count(o => o.alive && o.unitClass.isWarrior)).getOrElse(1)
    if (mateCount >= 2 && unit.squad.exists(_.units.exists(o =>
      o.alive && o.unitClass.isWarrior && With.framesSince(o.lastFrameStartingAttack) <= EngageAdvance.packFoughtWindowFrames)) &&
      ! combat.shouldRetreat) {
      Debugging.Probe.note("CloseGate", unit.id, "packfought")
      UnitControl.Declined
    } else if ( ! EngageAdvance.closesWhileCooling(unit.unitClass.melee, unit.cooldownLeft)) {
      // Cooling guns never close (owner order, 1Drag_v_1Zeal): the
      // charge would walk the duel in with nothing loaded - hold or
      // yield instead, the kite above owns every withdrawal and the
      // volley above owns every loaded frame. Blades keep closing
      // between swings through the same gate.
      Debugging.Probe.note("CloseGate", unit.id, "cooling")
      UnitControl.Declined
    } else if ( ! open) {
      // Decline ledger (owner order, 5Drag_v_Lings): an abstaining duel
      // stands the hull down on a stale attack order while melee chews
      // it - name the veto so the trace shows who stood the frame down.
      // Change-only, like every other probe.
      Debugging.Probe.note("CloseGate", unit.id, why)
      UnitControl.Declined
    } else if ( ! DuelGate.tradeWorth(unit, combat, combat.target)) {
      // Worth veto binds Close absolutely: charging outnumbered
      // donates the hull. Kite answers the same question per hull
      // through its own verdict instead of this gate.
      Debugging.Probe.note("CloseGate", unit.id, s"$why worth=false")
      UnitControl.Declined
    } else if (Micro.Actions.Combat.Maneuvering.ArtilleryKeepOff.unbeatenShells(unit)) {
      // Shell band veto (owner order): the keep-off owns feet inside
      // an unbeaten band, so the charge stands down instead of walking
      // in and bouncing every other frame.
      Debugging.Probe.note("CloseGate", unit.id, "shells")
      UnitControl.Declined
    } else if (combat.shouldRetreat) {
      // Retreat veto never silent-claims: a retreating hull with no
      // leg acting hands the frame to the cooling slide (which
      // always signs) instead of standing idle under a stale stage
      // label.
      UnitControl.Declined
    } else {
      unit.agent.act("Engage")
      combat.maneuvers.charge()
      UnitControl.Claimed
    }
  }
}
