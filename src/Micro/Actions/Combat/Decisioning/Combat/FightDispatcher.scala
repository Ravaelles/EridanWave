package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.Engage.{ClusterRejoinStage, FormationDuelStage}
import Micro.Agency.CommanderCore
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import Tactic.Squads.Decisions.{SquadRally, SquadState}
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
   * Pre-gates run before any hint: survival and retreat own the top
   * of the table whatever the kernel predicts.
   */
  private val preGatePhases: Set[FightPhase] =
    Set(FightPhase.Dodge, FightPhase.Retreat)

  /** March stages, hoisted once (F13): the backstop reads them per
    * unclaimed Closing frame instead of rebuilding a table map. */
  private val marchStages: Vector[(BehaviorStage, Boolean)] =
    FightFlow.order.find(_._1 == FightPhase.March).map(_._2).getOrElse(Vector.empty)

  /**
   * State-exclusive walk (owner order, unit-state dispatch): the
   * pre-gates first whatever the state says, then only the state's own
   * family in table order. No hint, no fallback into alien phases - a
   * fighting hull never marches, a kiting hull never dresses, an
   * advancing hull never duels. The walk gait keeps the old
   * Dodge-plus-March walk untouched: the march gait never duels past
   * its victims, whatever the state says.
   */
  def groupsFor(state: UnitState, walkTechnique: Boolean): Vector[(FightPhase, Vector[(BehaviorStage, Boolean)])] =
    if (walkTechnique) FightFlow.order.filter(g => g._1 == FightPhase.Dodge || g._1 == FightPhase.March)
    else {
      val allowed = UnitState.family(state)
      FightFlow.order.filter(g => preGatePhases(g._1) || allowed(g._1))
    }

  /**
   * Far-pack whitelist (owner order): past eight tiles the only
   * duel claims are survival (Dodge), leaving (Retreat) and the rally
   * walk home - the Formation duel stage carries the walk beside its dress legs (its
   * own gates own those frames), the cluster rejoins beside it, and
   * the march owns the feet through its own phase. Everything else
   * stands down instead of posing, chasing or milling.
   */
  private[Decisioning] def farAllowed(phase: FightPhase, stage: BehaviorStage): Boolean =
    preGatePhases(phase) || phase == FightPhase.March ||
      stage == FormationDuelStage || stage == ClusterRejoinStage

  def dispatch(unit: FriendlyUnitInfo, combat: Combat, techAdvance: Boolean, duelAdvance: Boolean, state: UnitState): (Boolean, Option[FightPhase], Boolean) = {
    // State-exclusive walk (owner order): pre-gates first whatever the
    // state says, then the walk covers only the state's family and
    // stops - no fallback into alien phases. A frame no leg of the
    // family claims is an explicit hold, named below, never a march
    // past the duel. March-owned feet keep the old Dodge-plus-March
    // walk untouched.
    // A forming squad never duels (owner order, 15Drag_v_16Drag): while
    // the line drills or holds formed, the dispatch walks the Advancing
    // family (dress plus march) whatever the snapshot says - no duel
    // walks a hull out of the forming line. One exception owns the
    // wounded hull (owner order, 1DragWounded; F1): a dragoon below the
    // contact-survival floor keeps the Kite phase while its squad
    // drills - the KiteDuelStage fast lane owns that frame, and the
    // KitePack allow-list already voted for it. Healthy hulls keep the
    // drill discipline, so the line never loses a sound gun to the
    // yield. Contact flips the squad to Fighting by itself; retreats
    // never form; lone hulls keep their duel. Time-bounded by the drill
    // clock with contact and pressure release, and the kernel
    // prediction keeps reading the snapshot (the shadow names the
    // forming frames instead of hiding them).
    val woundedKiting = Protoss.Dragoon(unit) &&
      unit.totalHealth < KiteProfiles.DragoonVsDragoons.contactHp
    val effectiveState = if (woundedKiting) UnitState.Kiting
    else if (unit.squad.exists(squad => {
      val form = SquadState.update(squad, With.frame)
      form == SquadState.FormationPending || form == SquadState.FormationReady
    })) UnitState.Advancing else state
    val walkTech = combat.techniqueIs(Techniques.Walk)
    val groups = groupsFor(effectiveState, walkTech)
    // Far-pack clamp (owner order): past eight tiles from the pack
    // centroid the hull rallies instead of dueling - survival, retreat
    // keep their claims, everything else
    // stands down so no leg poses, chases or mills instead of rejoining.
    // Squadless hulls keep today's dispatch (no pack means no leash to
    // measure) and the walk gait keeps its own (the march never duels).
    val packDistTiles = unit.squad.map(squad => {
      val home = if (unit.flying) squad.centroidAir else squad.centroidGround
      unit.pixelDistanceCenter(home) * Maff.inv32
    }).getOrElse(Double.PositiveInfinity)
    val farPack = SquadRally.clampsFar(unit.squad.isDefined, walkTech, packDistTiles)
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
        if (farPack && ! farAllowed(p, stage)) {
          phaseVetoed = true
        } else if (SquadState.allows(unit, stage.name)) {
          phaseRan = true
          val verdict = stage.shouldRun(unit, combat, ?(duel, duelAdvance, techAdvance))
          claimed = verdict.claimed
          if (claimed) {
            phase = Some(p)
            verdict.decisionKind.foreach(kind => Debugging.Probe.note("Decision", unit.id, kind.key))
          }
        } else phaseVetoed = true
        j += 1
      }
      if (phaseRan) ran += p else if (phaseVetoed) vetoed += p
      i += 1
    }
    // March backstop (owner order, unit-state follow-up N1): a Closing
    // frame with no claim and no foe in the contact band strands the
    // hull - the duel has no local business, so the march roams instead
    // of standing. Contact frames never backstop (the duel owns them),
    // kiting never backstops (the kite owns yielding absolutely). The
    // backstop claim reads as the predicted state in the shadow below,
    // never as a cross-family split - the walk did what the rule says.
    var backstopClaimed = false
    if (UnitState.backstopMarch(state, claimed, combat.foeNearContact)) {
      Debugging.Probe.note("MarchBackstop", unit.id, s"state=${state.key}")
      val march = marchStages
      var j = 0
      var phaseRan = false
      while (j < march.length && ! claimed) {
        val (stage, duel) = march(j)
        if (SquadState.allows(unit, stage.name)) {
          phaseRan = true
          claimed = stage.shouldRun(unit, combat, ?(duel, duelAdvance, techAdvance)).claimed
          if (claimed) { phase = Some(FightPhase.March); backstopClaimed = true }
        }
        j += 1
      }
      if (phaseRan) ran += FightPhase.March
    }
        // The bid window stays OPEN past the walk (F2): CombatEngagement
    // runs the tail inside it and this resolve arbitrates everything
    // posted, dispatch and tail alike - one resolve per engage. An
    // unready hull posts nothing (the door drops slept frames); the
    // resolve below only clears the window for the next unit.
    // Blank-duel tripwire (owner order, 5Drag_v_Lings): an unclaimed frame
    // names who owned it - phases the squad state vetoed outright versus
    // phases whose gates declined. State vetoes (scattered drill, chaos)
    // and doctrine declines (worth, outlier, holds) read identically in
    // the act chain; here they never do. Change-only. An unclaimed frame
    // inside the family is an explicit hold (owner order, unit-state
    // dispatch): the state owned the frame and no leg fired - the hull
    // keeps its orders instead of falling through to an alien phase.
    // The drill state is the one vintage the dispatcher read above -
    // the probe names it instead of re-ticking update (frame-cached,
    // but one read site owns the frame).
    if (!claimed) {
      Debugging.Probe.note("UnitHold", unit.id, s"state=${state.key}")
      val squadState = unit.squad.map(s => Tactic.Squads.Decisions.SquadState.state(s).toString).getOrElse("Squadless")
      Debugging.Probe.note("DuelBlank", unit.id, s"state=$squadState ran=[${ran.map(_.key).mkString(",")}] vetoed=[${vetoed.map(_.key).mkString(",")}] tech=${combat.technique}")
    }
    (claimed, phase, backstopClaimed)
  }
}
