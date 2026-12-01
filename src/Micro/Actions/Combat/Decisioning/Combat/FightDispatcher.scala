package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._

import Lifecycle.With
import Micro.Actions.BehaviorContract
import Micro.Agency.CommanderCore
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SquadState
import Utilities.?

/**
 * Fight dispatcher (owner order): walks phases in table order, stages
 * inside each phase, first claim wins the frame. Replaces the four
 * pipeline vectors plus the nested Charge order with one loop - the
 * stages keep their exact gates (including technique-state reads),
 * only the global order is new. Opens and resolves the unit bid window
 * once, like each loop did before. March-owned feet keep the old
 * Dodge-plus-March walk untouched.
 */
object FightDispatcher extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Pre-gates run before any hint: survival, crucial victims and
   * retreat own the top of the table whatever the kernel predicts.
   */
  private val preGatePhases: Set[FightPhase] =
    Set(FightPhase.Dodge, FightPhase.CrucialShoot, FightPhase.Retreat)

  def dispatch(unit: FriendlyUnitInfo, combat: Combat, techAdvance: Boolean, duelAdvance: Boolean, orderHint: Option[DuelOrder]): (Boolean, Option[FightPhase]) = {
    // Order-hinted walk (owner order): pre-gates first whatever the
    // kernel predicts, then the walk starts where the order points
    // and falls back downward on decline - the skipped prefix is the
    // measured blast radius (OrderShadow), today zero claimed frames.
    // March-owned feet keep the old Dodge-plus-March walk untouched.
    val start = FightPhaseKernel.hintStart(orderHint)
    val groups =
      if (combat.techniqueIs(Techniques.Walk)) FightFlow.order.filter(g => g._1 == FightPhase.Dodge || g._1 == FightPhase.March)
      else FightFlow.order.takeWhile(g => preGatePhases(g._1)) ++ FightFlow.order.dropWhile(g => g._1 != start)
    unit.agent.capturingBids = true
    unit.agent.bidReason = None
    var claimed = false
    var phase: Option[FightPhase] = None
    val ran = new scala.collection.mutable.ArrayBuffer[FightPhase]()
    val vetoed = new scala.collection.mutable.ArrayBuffer[FightPhase]()
    var i = 0
    while (i < groups.length && ! claimed) {
      val (p, stages) = groups(i)
      var j = 0
      var phaseRan = false
      var phaseVetoed = false
      while (j < stages.length && ! claimed) {
        val (stage, duel) = stages(j)
        if (SquadState.allows(unit, stage.name)) {
          phaseRan = true
          claimed = stage.shouldRun(unit, combat, ?(duel, duelAdvance, techAdvance)).claimed
          if (claimed) phase = Some(p)
        } else phaseVetoed = true
        j += 1
      }
      if (phaseRan) ran += p else if (phaseVetoed) vetoed += p
      i += 1
    }
    CommanderCore.resolveBids(unit)
    // Blank-duel tripwire (owner order, 5Drag_v_Lings): an unclaimed frame
    // names who owned it - phases the squad state vetoed outright versus
    // phases whose gates declined. State vetoes (scattered drill, chaos)
    // and doctrine declines (worth, outlier, holds) read identically in
    // the act chain; here they never do. Change-only.
    if ( ! claimed) {
      val state = unit.squad.map(s => Tactic.Squads.Decisions.SquadState.update(s, Lifecycle.With.frame).toString).getOrElse("Squadless")
      Debugging.Probe.note("DuelBlank", unit.id, s"state=$state ran=[${ran.map(_.key).mkString(",")}] vetoed=[${vetoed.map(_.key).mkString(",")}] tech=${combat.technique}")
    }

    (claimed, phase)
  }
}
