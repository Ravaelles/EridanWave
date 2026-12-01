package Micro.Actions.Combat.Decisioning

import Micro.Actions.BehaviorContract
import Micro.Agency.CommanderCore
import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SquadState
import Utilities.?

/**
 * Fight phases, in dispatch order (owner order, FightFlow): one ordered
 * place that decides WHAT the frame is for. Each phase answers one
 * question; the first phase whose stages claim owns the frame. Stages
 * below never decide - they only say HOW (one *Behavior leg per
 * decision, claimed through the stage and credited by name).
 *
 * Order rationale, each step earned: Dodge outranks everything (a hull
 * standing in storm trades its volley for burn ticks); CrucialShoot
 * outranks Retreat (a Scourge on the guarded hull dies even while
 * leaving); Retreat outranks Shoot (a leaving hull walks - the dying
 * volley lives inside Retreat as a one-frame spend, never as a plant);
 * Shoot outranks Kite (a loaded gun never yields ground - the cooldown
 * bands are disjoint by construction); blind Search outranks Kite and
 * Dress (a ghost the line does not hold against belongs to the mop-up -
 * the Hunt gate keeps the dress veto inside); Kite outranks Dress (a
 * cooling pressed hull yields instead of posing the line open); Dress outranks
 * Close (hold the line unless its release fires); Close outranks Search
 * and March (fight before travel). March-owned feet (Walk technique)
 * skip everything but Dodge - the old Walk-first order, stated plainly.
 */
sealed trait FightPhase { def key: String }

object FightPhase {

  case object Dodge extends FightPhase { val key: String = "Dodge" }

  case object CrucialShoot extends FightPhase { val key: String = "CrucialShoot" }

  case object Retreat extends FightPhase { val key: String = "Retreat" }

  case object Shoot extends FightPhase { val key: String = "Shoot" }

  case object Kite extends FightPhase { val key: String = "Kite" }

  case object Dress extends FightPhase { val key: String = "Dress" }

  case object Close extends FightPhase { val key: String = "Close" }

  case object Search extends FightPhase { val key: String = "Search" }

  case object March extends FightPhase { val key: String = "March" }
}

/**
 * Fight snapshot: flat per-frame reads the phase kernel decides off.
 * Every field is a plain boolean so the kernel stays pure and the
 * priority table below pins field by field - a reorder fails in the
 * suite, never in a game. Live dispatch walks the phase table with
 * the same order while stages keep their exact gates; this kernel is
 * its specification (unit suite), the StarEngine pilot's brain, and
 * the vocabulary of the trace - never a second implementation.
 */
final case class FightSnapshot(
  canAct: Boolean,
  dodgeNeeded: Boolean,
  marchOwnsFeet: Boolean,
  crucialVictimArmed: Boolean,
  retreatOrdered: Boolean,
  loadedShot: Boolean,
  kiteWanted: Boolean,
  dressHolds: Boolean,
  closeCalled: Boolean,
  searchWanted: Boolean)

object FightFlow extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Phase table: the whole duel dispatch on one screen. Each entry
   * names its stage plus which advance it reads (technique-origin
   * stages keep the technique advance, duel-origin stages the duel
   * advance - the two computations disagree on far-wait and posture
   * corners, and unifying them is a separate unit). First claim wins
   * across phases and inside them. March-owned feet (Walk technique)
   * run Dodge plus March only - the march gait never duels past its
   * victims, exactly like the old Walk-first order.
   */
  val order: Vector[(FightPhase, Vector[(BehaviorStage, Boolean)])] = Vector(
    FightPhase.Dodge -> Vector(
      (TechniquePipeline.AvoidEffectsStage, false),
      (TechniquePipeline.AvoidStage, false),
      (TechniquePipeline.StaticKeepOffStage, false),
      (TechniquePipeline.DodgeStage, false)),
    FightPhase.CrucialShoot -> Vector(
      (TechniquePipeline.AlwaysAttackStage, false)),
    FightPhase.Retreat -> Vector(
      (TechniquePipeline.PotshotStage, false),
      (TechniquePipeline.RearguardStage, false),
      (TechniquePipeline.RetreatStage, false)),
    FightPhase.Shoot -> Vector(
      (TechniquePipeline.AimStage, false),
      (TechniquePipeline.DragoonStandStage, false),
      (EngagePipeline.ContainFireStage, true),
      (EngagePipeline.VolleyDuelStage, true)),
    FightPhase.Search -> Vector(
      (TechniquePipeline.DarkTemplarHuntStage, false),
      (EngagePipeline.HuntStage, true)),
    FightPhase.Kite -> Vector(
      (EngagePipeline.KiteDuelStage, true),
      (TechniquePipeline.SuperKiteStage, false)),
    FightPhase.Dress -> Vector(
      (TechniquePipeline.AbuseStage, false),
      (EngagePipeline.FormationDuelStage, true),
      (EngagePipeline.ZealotLeashStage, true),
      (EngagePipeline.ClusterRejoinStage, true)),
    FightPhase.Close -> Vector(
      (TechniquePipeline.DragoonCarrierStage, false),
      (TechniquePipeline.DragoonMineDefuseStage, false),
      (TechniquePipeline.BrawlStage, false),
      (EngagePipeline.PushDuelStage, true),
      (EngagePipeline.ScavengeDuelStage, true),
      (EngagePipeline.CloseDuelStage, true)),
    FightPhase.March -> Vector(
      (TechniquePipeline.WalkStage, false),
      (EngagePipeline.AdvanceGateStage, true)))

  /** Every dispatched stage, for the registry and permission suites. */
  val allStages: Vector[BehaviorStage] =
    order.flatMap(_._2.map(_._1)) :+ EngagePipeline.CoolingSlideDuelStage

  /**
   * Phase kernel: pure priority over the snapshot. Field order is the
   * contract - Dodge beats march-owned feet, feet beat CrucialShoot,
   * CrucialShoot beats Retreat, Retreat beats Shoot, Shoot beats Search,
   * Search beats Kite, Kite beats Dress, Dress beats Close, Close beats
   * March. Retreat reads the squad verdict (held bus, overrules,
   * latches) - a wounded hull without squad orders never retreats
   * here. The PvZ dragoon rule arrives inside kiteWanted (wounded or
   * melee inside two tiles); the kernel only ranks it.
   */
  def phaseFor(s: FightSnapshot): FightPhase =
    if ( ! s.canAct) FightPhase.March // No orders, no duel: the feet belong to no fight.
    else if (s.dodgeNeeded) FightPhase.Dodge
    else if (s.marchOwnsFeet) FightPhase.March
    else if (s.crucialVictimArmed) FightPhase.CrucialShoot
    else if (s.retreatOrdered) FightPhase.Retreat
    else if (s.loadedShot) FightPhase.Shoot
    else if (s.searchWanted) FightPhase.Search
    else if (s.kiteWanted) FightPhase.Kite
    else if (s.dressHolds) FightPhase.Dress
    else if (s.closeCalled) FightPhase.Close
    else FightPhase.March

  /**
   * Production seam (thin game reads, decides nothing): builds the
   * snapshot the phase kernel ranks, field for field from today's
   * gates. Retreat reads the held verdict like the suite pins;
   * loadedShot repeats the Volley gate verbatim; kiteWanted reads the
   * shipped kite verdict (single holder - the engine formula stays the
   * StarEngine/spec approximation); dress reads the latched feet-owner; the hunt reuses its read-only latch; dodge
   * and march-feet read the technique itself, decided just before.
   * Crucial victims stay false: their pick executes shots, so the
   * seam cannot read it without splitting the kernel - the shadow
   * measures that gap, the split is queued.
   */
  def read(unit: FriendlyUnitInfo, combat: Combat): FightSnapshot = {
    val profile = Kiting.KiteProfiles.forUnit(unit)
    val dragoon = Kiting.KiteProfiles.asDragoon(profile)
    val threats = unit.matchups.threats.view.filter(_.likelyStillThere)
    val designatedInRange = combat.target.exists(t =>
      unit.inRangeToAttack(t) && VolleyDiscipline.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))
    val motionHeld = Tactic.Squads.Decisions.MotionVerdict.held(unit.id, With.frame)
    val target = unit.agent.toAttack
    FightSnapshot(
      canAct = unit.alive,
      dodgeNeeded = combat.techniqueIs(Techniques.Dodge),
      marchOwnsFeet = combat.techniqueIs(Techniques.Walk),
      crucialVictimArmed = false,
      retreatOrdered = Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame) &&
        ! Tactic.Squads.Decisions.ClusterPosture.overrulesRetreat(
          unit.squad.flatMap(_.battlePosture),
          Information.Battles.ArmyStrength.score(
            With.battles.globalAttack.us.skimStrengthUnits,
            With.battles.globalAttack.enemy.skimStrengthUnits)),
      loadedShot = VolleyDiscipline.shouldVolley(
        retreating = combat.shouldRetreat,
        unit.cooldownLeft,
        designatedInRange),
      kiteWanted = Kiting.KiteDecision.decide(
        dragoon,
        Kiting.KiteProfiles.asZealot(profile),
        Kiting.KiteSituation.read(unit, combat, dragoon)) != Kiting.StandDown,
      dressHolds = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Dress,
      closeCalled = Maff.minBy(threats)(unit.pixelDistanceEdge)
        .exists(f => unit.pixelDistanceEdge(f) > unit.pixelRangeAgainst(f)),
      searchWanted = HuntBehavior.shouldHunt(
        umsMode = With.umsMode,
        hasVisibleEnemies = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
        isWarrior = unit.unitClass.isWarrior,
        isReaver = Protoss.Reaver(unit),
        canMove = unit.canMove && ! unit.loaded,
        hasTarget = target.isDefined,
        targetVisible = target.forall(_.visible),
        targetBeyondPursuit = target.exists(t => unit.pixelsToGetInRange(t) > Formation.FormationHold.holdPursuitTiles * 32.0),
        targetBeyondSight = target.exists(t => ! t.visible && unit.pixelsToGetInRange(t) > unit.sightPixels + HuntBehavior.sightMarginPixels),
        verdictDuel = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Duel,
        dressHeld = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Dress) &&
        HuntBehavior.huntLatched(unit))
  }

  /**
   * Pre-gates run before any hint: survival, crucial victims and
   * retreat own the top of the table whatever the kernel predicts.
   */
  private val preGatePhases: Set[FightPhase] =
    Set(FightPhase.Dodge, FightPhase.CrucialShoot, FightPhase.Retreat)

  /**
   * First table phase for an order hint (suite-pinned): below the
   * pre-gates the walk starts where the kernel points - Fight loses
   * nothing (Shoot is fourth), Engage skips Shoot, Kite skips Shoot
   * and Search, Move skips down to Dress. Retreat and the gap hint
   * start right below the pre-gates.
   */
  private[Decisioning] def hintStart(hint: Option[DuelOrder]): FightPhase = hint match {
    case Some(DuelOrder.Engage) => FightPhase.Search
    case Some(DuelOrder.Kite)   => FightPhase.Kite
    case Some(DuelOrder.Move)   => FightPhase.Dress
    case _                      => FightPhase.Shoot
  }

  /**
   * Grouped first-claims dispatch: walks phases in table order, stages
   * inside each phase, first claim wins the frame. Replaces the four
   * pipeline vectors plus the nested Charge order with one loop - the
   * stages keep their exact gates (including technique-state reads),
   * only the global order is new. Opens and resolves the bid window
   * once, like each loop did before.
   */
  def dispatch(unit: FriendlyUnitInfo, combat: Combat, techAdvance: Boolean, duelAdvance: Boolean, orderHint: Option[DuelOrder]): (Boolean, Option[FightPhase]) = {
    // Order-hinted walk (owner order): pre-gates first whatever the
    // kernel predicts, then the walk starts where the order points
    // and falls back downward on decline - the skipped prefix is the
    // measured blast radius (OrderShadow), today zero claimed frames.
    // March-owned feet keep the old Dodge-plus-March walk untouched.
    val start = hintStart(orderHint)
    val groups =
      if (combat.techniqueIs(Techniques.Walk)) order.filter(g => g._1 == FightPhase.Dodge || g._1 == FightPhase.March)
      else order.takeWhile(g => preGatePhases(g._1)) ++ order.dropWhile(g => g._1 != start)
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
