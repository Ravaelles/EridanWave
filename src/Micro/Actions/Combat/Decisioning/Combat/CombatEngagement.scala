package Micro.Actions.Combat.Decisioning.Combat

import Debugging.DuelStarvation
import Debugging.HitsTaken
import Debugging.MotionMismatch
import Debugging.Probe
import Debugging.VolleyWaste
import Information.Battles.ArmyStrength
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Formation.{FormationHold, OverwhelminglyStronger}
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.Combat.Decisioning.Pack.PreyDrive
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ApproachEnemyFormation, ClusterRejoinBehavior, ZealotLeashBehavior}
import Micro.Actions.Combat.Decisioning.Combat.Kite.{TankHoldBehavior, TankHugBehavior}
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.Combat.Decisioning.Combat.Close.{CoolingSlideBehavior, IdleEngageBehavior, PushBehavior, ScavengeBehavior, SuicideEngageBehavior}
import Micro.Actions.Combat.Decisioning.Combat.Retreat.PotshotBehavior
import Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.UnitControl
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Kiting.{DuelScope, FacingAway, KiteDecision, KiteEngine, KiteProfiles, KiteSituation, StandDown}
import Micro.Agency.Commander
import Micro.Agency.CommanderCore
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Orders
import Micro.Targeting.TradeSense
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.ClusterPosture
import Tactic.Squads.Decisions.MarchDress
import Tactic.Squads.Decisions.MotionVerdict
import Tactic.Squads.Decisions.RetreatVerdict
import Tactic.Squads.Decisions.SquadState
import Tactic.Squads.Decisions.SuicideMission
import Utilities.DispatchBand
import Utilities.Latch
import Utilities.?
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold, CombatDistances, AttackIfReadyBehavior, ContainFireBehavior, GuardBreak}

class CombatEngagement(combat: Combat, unit: FriendlyUnitInfo) extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Pursuit latch (auto-registered, reset per game with the rest): once the
   * line breaks for a target past the pursuit horizon it stays broken until
   * contact or incoming fire. Without the memory the cap edge itself
   * becomes the new standoff - the line holds at twelve tiles instead of
   * twenty-five and the dummy still never dies. A live enemy pressing the
   * pack is never pursued: let them walk into the dressed line instead of
   * meeting them halfway - the vanguard takes its slot and the arc
   * receives the charge together. Pressing reads pack-relative (toward
   * the centroid), never per-hull: chargers converge on the pack, so a
   * per-hull read calls them fleeing from the back line. Passive and
   * fleeing targets keep the old walk-down.
   */
  private val pursuit = new Latch

  private def pursuing(): Boolean = {
    val packCentroid = unit.squad.map(squad =>
      ?(unit.flying, squad.centroidAir, squad.centroidGround))
    // Nobody gets left behind: the line walks a dummy down together, so
    // the pursuit waits until every warrior holds a slot - a straggler
    // chasing alone is the snake, and its slotless hold already covers
    // its feet until the arc has room.
    val unplacedWarriors = unit.squad.map(_.units.count(u =>
      u.alive && u.unitClass.isWarrior && u.formationEngage.isEmpty)).getOrElse(0)
    pursuit(
      unit.id,
      fires = combat.target.exists(t =>
        unit.pixelsToGetInRange(t) > FormationHold.holdPursuitTiles * 32.0
        && unplacedWarriors == 0
        && ! (t.visible && packCentroid.exists(t.speedApproaching(_) > 0))),
      releases = combat.target.forall(t =>
        unit.pixelsToGetInRange(t) <= FormationHold.holdReleaseTiles * 32.0)
        || unit.matchups.threatsInRange.exists(_.cooldownLeft > 0)
        || unit.matchups.engagedUpon)
  }

  private[Decisioning] def engage(techAdvance: Boolean): Boolean = {
    // AdjustLine first claim (owner order): while the squad is still
    // forming with a quiet pack, an ahead hull falls straight back to
    // the line instead of posing, dueling, charging or marching alone -
    // the dress, the march and every duel leg assume a formed line, so
    // nothing outranks the fallback. Positioning never owns a fighting
    // frame (architectural ban): the moment any mate fights, the duel
    // owns every frame and the verdict stands down. The verdict owns
    // the distinction, so no gate here can disagree with it.
    if (ApproachEnemyFormation.adjustLine(unit, combat)) return true
    // Cluster posture owns the duel (phase 4 of _COMBAT-REFACTOR.md):
    // Withdraw/Regroup walk the march, Fight/HoldLine duel. Explicit
    // all-ins bypass the cluster vote the way prey does: a suicide
    // mission or a yolo charge never walks home on a forecast.
    // Squads without a posture read the latched feet-owner (MotionVerdict)
    // instead of the raw consensus: a held duel owns the frame through
    // the sim seesaw, exactly like the dispatch gate above reads the
    // held retreat. One latched advance shared by both gates, so no
    // threshold inside either can flap the march against the duel.
    // A unit the march sent home does not duel on the way out even
    // when the cluster advances: its destination is home, the
    // rearguard and the Retreat maneuver above already spoke for it,
    // and dispatching it back into the fight is exactly the mixed
    // frame the retreat discipline exists to kill.
    // Committed UMS duelists advance while no retreat is held: the sim
    // forecasts trades, but a losing trade the unit can kite is still a
    // duel - without advance the technique never runs and the march
    // walks losing duels out of the map instead of kiting them. Same
    // held verdict the dispatch reads, so both gates agree. Retreating
    // units keep marching home.
    val umsDuelistAdvances = With.umsMode && unit.agent.commit &&
      ! (RetreatVerdict.heldArmy(With.frame) && ! ClusterPosture.overrulesRetreat(
        unit.squad.flatMap(_.battlePosture),
        ArmyStrength.score(
          With.battles.globalAttack.us.skimStrengthUnits,
          With.battles.globalAttack.enemy.skimStrengthUnits)))
    val advance = (unit.squad.flatMap(_.battlePosture) match {
      case Some(posture) => (ClusterPosture.advances(posture) || SuicideMission.held(unit) || With.yolo.active) && ! unit.squadIntent.marchHome
      case None =>
        // Latched feet-owner, not the raw consensus (owner order): a held
        // duel rides through the sim seesaw instead of flapping the march
        // and the duel every other frame. Withdraw never duels on the way
        // out; Dress and the open march keep the old consensus gate.
        EngageAdvance.posturelessAdvance(
          MotionVerdict.held(unit.id, With.frame),
          combat.fightConsensus,
          unit.squadIntent.marchHome)
    }) || umsDuelistAdvances
    // Arbitration window (live since Step 3): the stages stamp their
    // reason in the shared template and post UnitIntention bids; the
    // resolve issues the winner once - highest rank wins, first posted
    // wins ties. Loop control stays first-claims (later bodies carry
    // load-bearing side effects).
    unit.agent.capturingBids = true
    unit.agent.bidReason = None
    // FightFlow dispatch (owner order): one ordered table of phases
    // instead of the engage-plus-duel loops - the stages keep their
    // exact gates, only the global order is new. Opens and resolves
    // the bid window once.
    // State-exclusive dispatch (owner order, unit-state dispatch): the
    // state names who owns the frame, the walk covers only its family -
    // a fighting hull never marches, a kiting hull never dresses. The
    // snapshot doubles as the shadow input below, so prediction and
    // tally read one vintage.
    val snapshot = FightSnapshot.read(unit, combat)
    val predictedOrder = if (snapshot.dodgeNeeded) None else Some(DuelOrder.fromPhase(FightPhaseKernel.phaseFor(snapshot)))
    val unitState = UnitState.stateFor(snapshot)
    val (claimed, phase, backstopClaimed) = FightDispatcher.dispatch(unit, combat, techAdvance, advance, unitState)
    val claimedOrder = phase.filter(_ != FightPhase.Dodge).map(DuelOrder.fromPhase)
    // Order shadow (observability only): the kernel's order against the
    // dispatch's - agreement is the healthy state, a mismatch pair names
    // the phase the kernel misreads. Survival reads as a gap on both
    // sides, never as an order.
    Debugging.OrderShadow.tally(
      predictedOrder.map(_.key).getOrElse("-"),
      claimedOrder.map(_.key).getOrElse("-"),
      ready = unit.ready)
    // State shadow (observability only, zero behavior): the unit state's
    // family against the state owning the claimed phase - agreement is
    // the healthy state. A backstop claim reads as the predicted state,
    // never as a cross-family split: the walk did what the rule says,
    // and the MarchBackstop note names those frames. Survival reads as
    // a gap, like above.
    Debugging.OrderShadow.tallyState(
      unitState.key,
      if (backstopClaimed) unitState.key
      else phase.filter(_ != FightPhase.Dodge).map(UnitState.stateOfPhase).map(_.key).getOrElse("-"),
      ready = unit.ready)
    // Advance-split tripwire (observability only): a claimed fighting
    // frame riding exactly one advance - the technique and duel
    // computations disagree where it matters. Survival, verdict, feet
    // and prey run on their own authority, so only the duel-ownership
    // phases count (the kernel names them, the summary names the rest).
    if (claimed) phase.foreach(p =>
      if (Debugging.AdvanceSplit.counts(p.key) && techAdvance != advance) {
        if (techAdvance) Debugging.AdvanceSplit.bumpTechOnly(unit.id, unit.unitClass.toString, With.frame)
        else Debugging.AdvanceSplit.bumpDuelOnly(unit.id, unit.unitClass.toString, With.frame)
      })
    Debugging.Probe.note("Duel", unit.id, s"claimed=$claimed phase=${phase.map(_.key).getOrElse("-")} order=${claimedOrder.map(_.key).getOrElse("-")} pred=${predictedOrder.map(_.key).getOrElse("-")} ready=${unit.ready} tech=${combat.technique} techAdv=$techAdvance duelAdv=$advance")
    // Tail net (verbatim terminal): whoever the phases leave behind
    // cools down through it; vs Zerg and Terran it stands down and the
    // frame falls through to whoever runs after Combat, exactly like
    // the old dispatch tail did.
    if ( ! claimed) {
      // Stale-guard cover (owner order, Dragoons_v_Zealots): an unclaimed
      // warrior still holding its spawn PlayerGuard order with something
      // hittable attacks the nearest hittable foe instead of standing
      // through the frame. Cover, never doctrine - the dispatch owns
      // every claimed frame, so this only fires where nothing claimed.
      // The act credits GuardBreak and the probe names the last owner,
      // so the stall stays counted while the deeper unclaimed-frame hole
      // is diagnosed. Never retreats, never boards, never touches workers.
      val guardVictim = Maff.minBy(unit.matchups.targetsInRange)(unit.pixelDistanceEdge)
      val guardBroken = guardVictim.exists(victim =>
        GuardBreak.shouldBreak(
          isWarrior = unit.unitClass.isWarrior,
          loaded = unit.loaded,
          hasGuardOrder = unit.order == Orders.PlayerGuard,
          retreating = combat.shouldRetreat,
          hasHittable = true) && {
          Debugging.Probe.note("GuardBreak", unit.id, s"last=${unit.agent.lastAction.getOrElse("none")} order=${unit.order} target=$victim")
          unit.agent.act("GuardBreak")
          Commander.attack(unit, victim)
          true
        })
      // Live victims only (owner order): a stale fog memory or a
      // corpse never earns a walk - the tail would chase a ghost out
      // of the line instead of holding the concave. Edge-based
      // distance, the same vintage the forced window reads.
      val forceVictim = combat.target.filter(t => t.alive && t.visible &&
        GuardBreak.shouldForceDesignated(
          isWarrior = unit.unitClass.isWarrior,
          canMove = unit.canMove,
          advance = advance,
          mayFight = unit.squad.map(s => Tactic.Squads.Decisions.SquadState.mayFight(s, With.frame)).getOrElse(true),
          drilling = Tactic.Squads.MarchOrders.isDrilling(unit),
          retreating = combat.shouldRetreat,
          totalHp = unit.totalHealth,
          designatedBeyondTiles = unit.pixelsToGetInRange(t) * Maff.inv32))
      // Designated-victim cover (owner order, 4+3Zeal): an unclaimed
      // hull with a designated victim just out of reach walks it down
      // instead of posing - the duel abstained and the march never
      // picked it up, but the pick sits two tiles out. Closein walk,
      // never a chase order: attack orders follow deserters out of the
      // line and feed the grind piecemeal (A/B: direct attacks fed lone
      // chasers, k2), while a firing position holds the concave.
      // Drilling hulls hold the line instead. Same cover shape as the
      // guard break: only unclaimed frames, act names the owner.
      val forceBroken = forceVictim.exists(victim => {
        Debugging.Probe.note("DesignatedAttack", unit.id, s"last=${unit.agent.lastAction.getOrElse("none")} order=${unit.order} target=$victim")
        unit.agent.act("DesignatedAttack")
        Commander.attack(unit, victim)

        true
      })
      val tailClaimed = guardBroken || forceBroken || (Tactic.Squads.Decisions.SquadState.allows(unit, EngagePipeline.CoolingSlideDuelStage.name) && EngagePipeline.CoolingSlideDuelStage.shouldRun(unit, combat, advance).claimed)
      if ( ! tailClaimed) {
        Debugging.Probe.note("Duel", unit.id, s"terminal-declined advance=$advance tech=${combat.technique}")
        // Explicit hold in contact (owner order, unit-state dispatch):
        // the state owned the frame, the family abstained, the tail
        // abstained too, and a live visible warrior stands inside our
        // reach plus two - the hull keeps its orders instead of falling
        // through to whoever runs after Combat. Probe only, never an
        // order: issuing here would cancel the firing solution the
        // volley above may spend next frame. Change-only. Same vintage
        // the snapshot wrote above, never a second read.
        if (combat.foeNearContact)
          Debugging.Probe.note("UnitHold", unit.id, s"contact-abstain state=${unitState.key}")
      }
    }

    if (unit.ready) {
      resolveBreakFormation()
      // A pursuit in progress is never re-dressed: the hold would re-arm
      // at the cap edge and the march would stall twelve tiles out.
      if ( ! pursuing()) applyFormationHold()
      if (With.configuration.formationAudit) {
        Debugging.FormationAudit.noteBreakState(
          With.frame,
          unit.id,
          unit.unitClass.toString,
          combat.breakFormationToAttack,
          unit.formationEngage.isDefined,
          combat.target.map(t => unit.pixelsToGetInRange(t) / 32.0),
          combat.target.map(_.unitClass.toString))
      }

      if ( ! combat.breakFormationToAttack) {
        unit.agent.perch.clear()
      }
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
      // in the same band judges the plant the same way. Read after the
      // dispatch, never before it: the pre-dispatch order belongs to
      // last frame, so every volley fired after a step counted as waste
      // even though the shot landed. Only ready frames are judged - a
      // slept frame owns no orders, and its starvation is counted
      // beside it instead. Near means seen: fogged ghosts cannot be
      // shot, so holding at them counts nothing.
      val enemyInBonusReach = unit.matchups.targets.exists(t =>
        t.visible && VolleyWaste.inBonusReach(unit.pixelsToGetInRange(t)))
      VolleyWaste.bump(unit.id, unit.unitClass.toString, unit.cooldownLeft, enemyInBonusReach, unit.order, unit.unitClass.isWarrior,
        frame = With.frame, staleFrames = With.latency.latencyFrames + 1,
        // Leaving hulls walk (owner order, FightFlow Retreat): a loaded
        // gun moving home is the verdict, never waste. Standing silent
        // still counts below - a failed potshot donates the volley.
        retreating = combat.shouldRetreat,
        hasHittableNear = enemyInBonusReach,
        standingStill = unit.speed < 1.0,
        framesSinceAttack = With.framesSince(unit.lastFrameStartingAttack),
        periodFrames = unit.cooldownMaxAirGround,
        latencyFrames = With.latency.latencyFrames)
      // Hits-taken ledger, every frame (owner order): every hp drop
      // counts as a landed hit, no matter the guns - slept frames take
      // hits too, and the old ready-gate read 3 against Times hit 141.
      // The kite answers for it at game end.
      if (unit.unitClass.isWarrior) HitsTaken.bump(unit.id, unit.unitClass.toString, unit.totalHealth)
    } else {
      // Unready on entry: no bids were posted (the seam drops slept
      // frames), the resolve only clears the window for the next unit.
      CommanderCore.resolveBids(unit)
      // Tripwire for starved duels: the dispatch voted for the duel but
      // the legs never ran - a sleeping march or a legacy brain issuing
      // orders ahead of the technique does exactly this. Counted, not
      // probed: one integer per frame, read once at game end. Unclaimed
      // sleep is rhythm, never starvation. The lost split judges the
      // hole: a hot gun slept through with something hittable in reach
      // is a lost volley, an empty sky or a cooling gun is rhythm no
      // verdict can shoot - those frames count for the census but never
      // report.
      DuelStarvation.bump(unit.id, unit.unitClass.toString, claimed, unit.cooldownLeft <= 0, unit.matchups.targetsInRange.nonEmpty)
      // Hits land on slept frames too - the ready-gate above never sees
      // them, so the ledger starves while Times hit climbs.
      if (unit.unitClass.isWarrior) HitsTaken.bump(unit.id, unit.unitClass.toString, unit.totalHealth)
    }
    unit.unready
  }

  // Formation resolution: break for the attack once no formation exists,
  // the target is approached, close, or yolo overrules. Past the pursuit
  // horizon the formation is a freeze, not a line: no living enemy holds
  // still that far out while staying a threat, so break and walk it down
  // instead of dressing for a fight that never starts (UMS duels held a
  // twenty-tile standoff against passive hulls until the timeout).
  // A slotless straggler holds while its formed pack stands calm
  // (owner order, 8Zeal_v_LingUp): with no pixel of its own, breaking
  // means walking at the foe alone - the snake. The march owns its feet
  // (rally home on ladder, hold on UMS) until contact or the pack fight,
  // then it joins like everyone else. Formless packs fight as before.
  private def resolveBreakFormation(): Unit = {
    combat.breakFormationToAttack  = unit.formationEngage.isEmpty && ! slotlessHolds()
    combat.breakFormationToAttack ||= pursuing()
    combat.breakFormationToAttack ||= combat.target.exists(targ =>
      // Maintain formation if we're not ready to attack yet
      combat.distances.readyToApproachTarget
      // Maintain formation until arriving at a fight or the destinatation.
      // Melee arrives with the pack fight, not at sight or with a merely
      // assigned battle: a seen target eight tiles out is a slot-walk and
      // receive, never a charge - the line broke for screens and met the
      // main force piecemeal. Solo contact still breaks below, ranged
      // keeps the sight approach.
      && ((unit.battle.isDefined && ! unit.unitClass.melee)
        || (! unit.unitClass.melee && (unit.pixelDistanceEdge(targ) <= unit.sightPixels || (unit.pixelDistanceEdge(targ) <= 256 && targ.visible)))
        || (unit.unitClass.melee && combat.squadEngagedUpon))
      // Maintain formation while flanking
      && ! unit.formationEngage.exists(_.flanking)
      // Maintain formation until battle breaks out
      && ( ! combat.formationHelpsEngage || combat.squadEngagedUpon))
    combat.breakFormationToAttack ||= ! unit.formationEngage.exists(_.flanking) && combat.target.exists(unit.pixelsToGetInRange(_) < Math.max(0, 128 * unit.confidence11))
    combat.breakFormationToAttack ||= With.yolo.active
    combat.breakFormationToAttack ||= breakForPrey()
    combat.breakFormationToAttack ||= matePressed()
  }

  /**
   * Contact-any release (owner order, 8Drag mirror): a pressed mate
   * breaks this hull's dress - the pack joins the bite instead of
   * posing in slots while the vanguard duels alone. Drill keeps its
   * window (no contact anywhere means no release), and sight-only
   * approaches keep dressing: only real contact (bitten, threatened
   * or shooting) releases. Pure flags for the suite; the seam reads
   * the mates.
   */
  private def matePressed(): Boolean =
    unit.squad.exists(squad => squad.units.exists(o =>
      o.id != unit.id && o.alive &&
        (o.matchups.engagedUpon || o.matchups.threatsInRange.nonEmpty || o.matchups.targetsInRange.nonEmpty ||
          Tactic.Squads.MarchOrders.chaseContact(o, KiteProfiles.forUnit(o)))))

  /**
   * Helpless-prey break (owner order, 8Zeal_v_LingUp): workers-only
   * contacts break at any range (nothing shoots back), but a 3:1 skim
   * breaks only at contact range - a screen at 8-12 tiles is bait for
   * the unseen main force, not mop-up, and the audit watched the line
   * dissolve for it in the first seconds. The dressed line lets the
   * screen walk in instead of trickling out to meet it.
   */
  private def breakForPrey(): Boolean = {
    if ( ! EngagePipeline.preyDrive(unit)) return false

    val targets = unit.matchups.targets
    val workersOnly = targets.nonEmpty && targets.forall(_.unitClass.isWorker)

    workersOnly || combat.target.exists(t =>
      unit.pixelsToGetInRange(t) < Math.max(0, 128 * unit.confidence11))
  }

  /**
   * Slotless hold (owner order, 8Zeal_v_LingUp): a warrior with no
   * placement in a standing formation holds instead of breaking while
   * its pack stands calm - no pixel means no slot to walk, and breaking
   * means a lone walk at the foe. Contact and pack fights still break.
   */
  private def slotlessHolds(): Boolean =
    unit.unitClass.isWarrior &&
      unit.formationEngage.isEmpty &&
      unit.squad.exists(_.formationEngage.isDefined) &&
      unit.matchups.targetsInRange.isEmpty &&
      unit.matchups.threatsInRange.isEmpty &&
      ! combat.squadEngagedUpon

  // Hold the line while a LONGER-RANGED combat target sits well beyond
  // our firing range: keep formation slots and let the enemy come to us
  // instead of chasing piecemeal into answered fire. Against equal or
  // shorter reach the line never holds - walking into the first volley
  // wins it, so the duel closes instead of posing.
  // Only what can shoot back on the ground holds the line (isHoldableTarget):
  // air-only statics like Turrets never pin a formation - they cannot
  // answer a Dragoon, so the line marches them down instead of posing.
  // Buildings that shoot ground (Sunkens, Cannons) still hold it.
  // Inside ~1 tile of the range the fight starts - the unit steps in and
  // shoots. The hold also releases once the fight is on for this unit: an
  // enemy in range whose weapon is cooling down (it opened fire), or this
  // unit itself inside an enemy's range. A squad mate shooting elsewhere
  // must not turn the whole line into a charge. Melee must still close,
  // flankers must still circle, and an explicit yolo overrules.
  private def applyFormationHold(): Unit = {
    lazy val hold = combat.target.exists(t =>
      FormationHold.shouldHoldLine(
        tilesBeyondRange  = unit.pixelsToGetInRange(t) / 32.0,
        melee             = unit.unitClass.melee,
        hasFormation      = unit.formationEngage.isDefined,
        flanking          = unit.formationEngage.exists(_.flanking),
        unitEngaged       = unit.matchups.engagedUpon,
        enemyFired        = unit.matchups.threatsInRange.exists(_.cooldownLeft > 0),
        targetHoldable    = FormationHold.isHoldableTarget(
          t.unitClass.isWarrior,
          t.unitClass.attacksGround,
          t.unitClass.isBuilding,
          t.unitClass.isCombatBuilding),
        enemyOutranges    = t.pixelRangeAgainst(unit) > unit.pixelRangeAgainst(t) + 16.0))
    combat.target.foreach(t => Probe.note("Hold", unit.id, f"form=${unit.formationEngage.isDefined} flank=${unit.formationEngage.exists(_.flanking)} me=${unit.matchups.engagedUpon} fired=${unit.matchups.threatsInRange.exists(_.cooldownLeft > 0)} beyond=${unit.pixelsToGetInRange(t) / 32.0}%.1f hold=$hold target=${t.id}"))
    if ( ! OverwhelminglyStronger.skipFormation(unit) && ! With.yolo.active && hold) {
      combat.breakFormationToAttack = false
    }
  }
}
