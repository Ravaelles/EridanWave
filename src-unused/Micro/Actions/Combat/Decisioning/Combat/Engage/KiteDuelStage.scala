package Micro.Actions.Combat.Decisioning.Combat.Engage

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Kite.{TankHoldBehavior, TankHugBehavior}
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.UnitControl
import Micro.Actions.Combat.Decisioning.Kiting.{KiteDecision, KiteProfiles, KiteSituation, StandDown}
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.{DispatchBand}
import Debugging.{Probe}

/**
 * Kite while cooling (owner order, FightFlow KITE): pressed hulls
 * yield ground instead of dying in place or donating the line.
 * Shares the Charge gate below minus the worth veto - the veto
 * assumes retreat answers, but the fight vote stands, so abstaining
 * donates the hull on a stale attack order (5Drag_v_Lings). The
 * worth veto keeps guarding the close below; the kite legs own the
 * frame here (loaded volleys plant, cooling hulls yield).
 */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object KiteDuelStage extends BehaviorStage("Kite", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull may yield: the legs gate the how below.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined

    val (open, why) = DuelGate.kiteGate(unit, combat)
    // Cooldown-kite allow (change-only): the duel gate would have
    // stood the frame down, the PvZ bar opens it instead - visible
    // so batches can count how often the bar owns the entry.
    if (open && why.contains("cooldownKite")) Debugging.Probe.note("KiteGate", unit.id, "open " + why)
    // Wounded fast lane (owner order, 1DragWounded): a dragoon below
    // the contact-survival floor never waits for the duel gate - the
    // march walks it thirty frames with the zealot on its back before
    // the Kite phase ever owns a frame, and the dying hull donates
    // itself standing. The kite legs own the frame outright instead.
    // Healthy hulls keep today's gate; dragoons only, like the
    // absolutes kernel beside the legs.
    if (Protoss.Dragoon(unit) && unit.totalHealth < KiteProfiles.DragoonVsDragoons.contactHp) {
      Debugging.Probe.note("KiteGate", unit.id, "woundedfast")
      if (TankHugBehavior.run(unit, combat) || KiteAwayBehavior.run(unit, combat) || TankHoldBehavior.run(unit, combat)) return UnitControl.Claimed

      return UnitControl.Declined
    }

    val allowed = if (open) true else {
      // Verdict fallback (owner order, ZDZD): the duel permission
      // reads a different reach picture than the shipped kite verdict,
      // and the Kite>- frames prove it - the kernel orders a yield the
      // gate never lets through. When the verdict holder says kite
      // and no safety veto stands, the frame belongs to the kite legs
      // below instead of the blank. Same verdict the kernel, the legs
      // and the suite read; safety vetoes stay absolute.
      val profile = KiteProfiles.forUnit(unit)
      val dragoon = KiteProfiles.asDragoon(profile)
      val sight = KiteSituation.read(unit, combat, dragoon)
      val verdict = KiteDecision.decide(dragoon, KiteProfiles.asZealot(profile), sight)
      val (safe, safetyWhy) = DuelGate.safetyOf(unit, combat)
      val verdictClaim = DuelGate.claimsOnVerdict(
        permissionOpen = false,
        verdictWantsKite = verdict != StandDown,
        safetyClear = safe)
      if (verdictClaim) Debugging.Probe.note("KiteGate", unit.id, "verdict " + safetyWhy)
      else Debugging.Probe.note("KiteGate", unit.id, why)

      verdictClaim
    }
    if ( ! allowed) UnitControl.Declined
    // Tanks are never closed: the hold stands off siege and unsieged
    // guns alike instead of walking into unanswered fire. TankHug
    // keeps its point-blank exception above, the kite keeps its
    // fighting withdrawal - only the raw charge yields to the hold.
    // The act logs the veto, so the trace shows the hold instead of
    // a silent march-in. The old Approach leg is gone, merged into
    // the Formation governor: one line, one advancer.
    else if (TankHugBehavior.run(unit, combat) || KiteAwayBehavior.run(unit, combat) || TankHoldBehavior.run(unit, combat)) UnitControl.Claimed
    else UnitControl.Declined
  }
}
