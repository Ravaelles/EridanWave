package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.Engage.{AdvanceGate, BreakFormation, EngagementAudit, EngagementTail}
import Micro.Agency.CommanderCore
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Engagement orchestration (owner order, FightFlow): sequences the
 * duel frame - dress first claim, advance vote, bid window, snapshot
 * and dispatch, audit shadows, tail covers, formation resolution,
 * frame ledgers. Every verdict lives in its own stage, kernel or seam
 * (the Engage subfolder beside this file); this class owns the order
 * and nothing else. It depends on narrow stage seams, never on their
 * reads.
 */
class CombatEngagement(combat: Combat, unit: FriendlyUnitInfo) extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  private[Decisioning] def engage(techAdvance: Boolean): Boolean = {
    // Who duels: the posture, the mission, the latch or the committed
    // UMS duelist - one vote, so the march and the technique agree.
    val advance = AdvanceGate.advance(unit, combat)
    // Frame posture (owner order: one question, one decider): the vote
    // above plus the straggler and retreat reads name exactly one
    // posture per frame - advisory and probed today, execution migrates
    // posture by posture. Legs never re-derive it.
    val posture = AdvanceGate.posture(unit, advance)
    Debugging.Probe.note("Posture", unit.id, posture.key)
    // Arbitration window (live since Step 3): the stages stamp their
    // reason in the shared template and post UnitIntention bids; the
    // resolve issues the winner once - highest rank wins, first posted
    // wins ties. Loop control stays first-claims (later bodies carry
    // load-bearing side effects).
    unit.agent.capturingBids = true
    unit.agent.bidReason = None
    // FightFlow dispatch (owner order): one ordered table of phases
    // instead of the engage-plus-duel loops - the stages keep their
    // exact gates, only the global order is new. State-exclusive: the
    // state names who owns the frame, the walk covers only its family.
    // The snapshot doubles as the shadow input below, so prediction
    // and tally read one vintage.
    val snapshot = FightSnapshot.read(unit, combat)
    val predictedOrder = if (snapshot.dodgeNeeded) None else Some(DuelOrder.fromPhase(FightPhaseKernel.phaseFor(snapshot)))
    val unitState = UnitState.stateFor(snapshot)
    val (claimed, phase, backstopClaimed) = FightDispatcher.dispatch(unit, combat, techAdvance, advance, unitState)
    EngagementAudit.auditDispatch(unit, combat, techAdvance, advance,
      EngagementAudit.FrameAudit(snapshot, predictedOrder, unitState, phase, claimed, backstopClaimed))
    // Tail net, INSIDE the bid window (F2, one resolve per engage): the
    // dispatch left the window open, so the tail's orders post as bids
    // and the single resolve below arbitrates dispatch and tail alike -
    // never a second, unarbitrated writer after it. Whoever the phases
    // leave behind cools down through it. Only ready hulls post (the
    // door drops slept frames); the unready branch resolves below to
    // clear the same window.
    val tailClaimed = if (!claimed) EngagementTail.run(unit, combat, advance, unitState) else false

    if (unit.ready) {
      // The one resolve: dispatch and tail bids arbitrate here, once.
      // BreakFormation afterwards only sets combat flags (plus clears
      // the perch) - it issues no order, so it never races the winner.
      CommanderCore.resolveBids(unit)
      BreakFormation.resolve(unit, combat)
      EngagementAudit.auditReady(unit, combat)
    } else {
      // Unready on entry: no bids were posted (the seam drops slept
      // frames), the resolve only clears the window for the next unit.
      CommanderCore.resolveBids(unit)
      EngagementAudit.auditUnready(unit, combat, claimed || tailClaimed)
    }
    unit.unready
  }
}
