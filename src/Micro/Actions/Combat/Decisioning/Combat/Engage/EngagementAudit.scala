package Micro.Actions.Combat.Decisioning.Combat.Engage

import Debugging.{AdvanceSplit, DuelStarvation, HitsTaken, MotionMismatch, OrderShadow, Probe, VolleyWaste}
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.{Combat, DuelOrder, FightPhase, FightSnapshot, UnitState}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.MotionVerdict

/**
 * Engagement audit (observability only, zero behavior): the kernel's
 * order against the dispatch's, the unit state's family against the
 * owning phase, the advance-split tripwire, the end-of-game ledgers
 * (lost volleys, wasted volleys, hits taken, duel marches). Agreement
 * is the healthy state; a mismatch names the phase the kernel
 * misreads. Survival reads as a gap, never an order or a starvation.
 * CombatEngagement sequences, never counts.
 */
object EngagementAudit {

  /** One frame's dispatch read: everything the audit tallies below. */
  final case class FrameAudit(
    snapshot: FightSnapshot,
    predicted: Option[DuelOrder],
    unitState: UnitState,
    phase: Option[FightPhase],
    claimed: Boolean,
    backstopClaimed: Boolean)

  /**
   * Dispatch shadows (owner order, unit-state dispatch): the shadow
   * input doubles as the snapshot above, so prediction and tally read
   * one vintage. A backstop claim reads as the predicted state, never
   * as a cross-family split: the walk did what the rule says, and the
   * MarchBackstop note names those frames.
   */
  def auditDispatch(unit: FriendlyUnitInfo, combat: Combat, techAdvance: Boolean, advance: Boolean, audit: FrameAudit): Unit = {
    val claimedOrder = audit.phase.filter(_ != FightPhase.Dodge).map(DuelOrder.fromPhase)
    OrderShadow.tally(
      audit.predicted.map(_.key).getOrElse("-"),
      claimedOrder.map(_.key).getOrElse("-"),
      ready = unit.ready)
    OrderShadow.tallyState(
      audit.unitState.key,
      if (audit.backstopClaimed) audit.unitState.key
      else audit.phase.filter(_ != FightPhase.Dodge).map(UnitState.stateOfPhase).map(_.key).getOrElse("-"),
      ready = unit.ready)
    // Advance-split tripwire (observability only): a claimed fighting
    // frame riding exactly one advance - the technique and duel
    // computations disagree where it matters. Survival, verdict, feet
    // and prey run on their own authority, so only the duel-ownership
    // phases count (the kernel names them, the summary names the rest).
    if (audit.claimed) audit.phase.foreach(p =>
      if (AdvanceSplit.counts(p.key) && techAdvance != advance) {
        if (techAdvance) AdvanceSplit.bumpTechOnly(unit.id, unit.unitClass.toString, With.frame)
        else AdvanceSplit.bumpDuelOnly(unit.id, unit.unitClass.toString, With.frame)
      })
    Probe.note("Duel", unit.id, s"claimed=${audit.claimed} phase=${audit.phase.map(_.key).getOrElse("-")} order=${claimedOrder.map(_.key).getOrElse("-")} pred=${audit.predicted.map(_.key).getOrElse("-")} ready=${unit.ready} tech=${combat.technique} techAdv=$techAdvance duelAdv=$advance")
  }

  /**
   * Ready-frame ledgers (owner order): the L1 rivalry tripwire (duel
   * legs issuing while the march holds Withdraw), the wasted-volley
   * ledger and the hits-taken ledger. Read after the dispatch, never
   * before: the pre-dispatch order belongs to last frame, so every
   * volley fired after a step counted as waste even though the shot
   * landed. Only ready frames are judged - a slept frame owns no
   * orders. Near means seen: fogged ghosts cannot be shot, so holding
   * at them counts nothing.
   */
  def auditReady(unit: FriendlyUnitInfo, combat: Combat): Unit = {
    // L1 rivalry tripwire: the duel legs issued while the march holds
    // Withdraw - the technique fights a walk-home. Release noise never
    // reaches the ledger threshold; sustained streaks report at game end.
    if (unit.unready && MotionVerdict.held(unit.id, With.frame) == MotionVerdict.Withdraw) {
      MotionMismatch.bumpDuel(unit.id, unit.unitClass.toString, With.frame)
    }
    // Wasted-volley ledger, end of frame: a loaded gun with an enemy
    // inside gun range plus the four-tile band that ends the frame
    // moving judges the kite - it must fall, kills must not. A loaded
    // gun standing still and silent past a full period with an enemy
    // in the same band judges the plant the same way. Leaving hulls
    // walk (owner order, FightFlow Retreat): a loaded gun moving home
    // is the verdict, never waste. Standing silent still counts below
    // - a failed potshot donates the volley.
    val enemyInBonusReach = unit.matchups.targets.exists(t =>
      t.visible && VolleyWaste.inBonusReach(unit.pixelsToGetInRange(t)))
    VolleyWaste.bump(unit.id, unit.unitClass.toString, unit.cooldownLeft, enemyInBonusReach, unit.order, unit.unitClass.isWarrior,
      frame = With.frame, staleFrames = With.latency.latencyFrames + 1,
      // Leaving hulls walk (owner order, FightFlow Retreat): a loaded
      // gun moving home is the verdict, never waste.
      retreating = combat.shouldRetreat,
      hasHittableNear = enemyInBonusReach,
      standingStill = unit.speed < 1.0,
      framesSinceAttack = With.framesSince(unit.lastFrameStartingAttack),
      periodFrames = unit.cooldownMaxAirGround,
      latencyFrames = With.latency.latencyFrames,
      // Idle blades (owner order, 4+3Zeal): the pack fights while this
      // melee hull stands silent on an unchanged position - the Close
      // stander the speed ledger never sees.
      isMelee = unit.unitClass.melee,
      squadFought = unit.squad.exists(_.units.exists(o =>
        o.alive && o.unitClass.isWarrior && With.framesSince(o.lastFrameStartingAttack) <= VolleyWaste.meleeIdleWindowFrames)),
      movedTilesLookback = unit.pixelDistanceCenter(unit.previousPixel(VolleyWaste.idleLookbackFrames)) * Mathematics.Maff.inv32,
      totalHealth = unit.totalHealth)
    // Hits-taken ledger, every frame (owner order): every hp drop
    // counts as a landed hit, no matter the guns - slept frames take
    // hits too, and the old ready-gate read 3 against Times hit 141.
    // The kite answers for it at game end.
    if (unit.unitClass.isWarrior) HitsTaken.bump(unit.id, unit.unitClass.toString, unit.totalHealth)
  }

  /**
   * Unready-frame ledgers (owner order): the tripwire for starved
   * duels - the dispatch voted for the duel but the legs never ran.
   * Counted, not probed: one integer per frame, read once at game end.
   * Unclaimed sleep is rhythm, never starvation. The lost split judges
   * the hole: a hot gun slept through with something hittable in reach
   * is a lost volley, an empty sky or a cooling gun is rhythm no
   * verdict can shoot. Hits land on slept frames too - the ready-gate
   * above never sees them, so the ledger starves while Times hit climbs.
   */
  def auditUnready(unit: FriendlyUnitInfo, combat: Combat, claimed: Boolean): Unit = {
    DuelStarvation.bump(unit.id, unit.unitClass.toString, claimed, unit.cooldownLeft <= 0, unit.matchups.targetsInRange.nonEmpty, totalHealth = unit.totalHealth)
    if (unit.unitClass.isWarrior) HitsTaken.bump(unit.id, unit.unitClass.toString, unit.totalHealth)
  }
}
