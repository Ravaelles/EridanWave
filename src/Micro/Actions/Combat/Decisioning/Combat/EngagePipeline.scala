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

/**
 * Engage pipelines (one explicit place, first claim wins): the duel
 * dispatch and its engage gate share this registry. Reorder by moving a
 * line, disable by commenting one out; bands say which arbitration each
 * stage fights in. Pinned by EngageStageGatesSuite and DuelStageGatesSuite. Every expression
 * below is the old ladder line verbatim - the lists change the shape,
 * never the behavior.
 */
private[Decisioning] object EngagePipeline {

  /**
   * Brace latch (owner order, 1Drag_v_1Zeal): a stop reads as no
   * closing, so an unlatched brace gate would flap march/hold every
   * other frame - hold once, hold through the threat, release when it
   * ends. Shared by the march brace and the fight forced attack below:
   * whoever owns the approach releases the other's hold, so no stale
   * brace fires behind a forced attack.
   */
  private val braceLatch = new Utilities.Latch

  /**
   * Contain fire (first claim): a ready weapon shoots instead of
   * dressing past the kill. Any hull the dispatch sends here - the
   * fight vote and the hittable target gate the shot below.
   */
  object ContainFireStage extends BehaviorStage("ContainFire", DispatchBand.High, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(ContainFireBehavior.run(unit))
  }

  /**
   * Blind mop-up (second claim): a warrior with fight consensus but
   * no useful target walks the nearest remembered hittable enemy down -
   * with no live enemy in sight the timeout is the only alternative.
   * Gated on zero visible enemy warriors inside the behavior: any live
   * contact owns the frame through the duel and the formation, never a
   * ghost hunt. Unit contract beside the behavior; the map, the target
   * and the verdict gate below.
   */
  object HuntStage extends BehaviorStage("Hunt", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = HuntBehavior.appliesToUnit(unit)
    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = HuntBehavior.appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      // The dressed line owns outranged frames: hunting a ghost the line
      // holds against only walks it out of formation. Visible prey and
      // contacts belong to the duel and the hunt below untouched.
      // The roam latch rides through distant sighting blips (one holder
      // with the Walk roam below), local contact releases it.
      if (ApproachEnemyFormation.eligible(unit, combat)) UnitControl.Declined
      else UnitControl.claimedIf(HuntBehavior.run(unit, HuntBehavior.roamHeld(unit)))
  }

  /**
   * No advance, no prey (third claim): walk the march instead of
   * dueling. Any hull - the gait is the march's, not a duel's.
   */
  object AdvanceGateStage extends BehaviorStage("AdvanceGate", DispatchBand.Low, UnitIntentionReason.March) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    /**
     * Outlier rally first: a hull fighting alone ahead of a clean
     * pack walks home to the live centroid whatever the march voted
     * - same feet as the terminal below, so the gait never splits
     * the frame against it. Templars never rally: the escort owns
     * their feet outright (march side), so the duel stands down
     * instead of yo-yoing home against it. Observers never rally:
     * the eye belongs ten tiles past the foremost hull (BeDetector
     * scout), and rallying it home blinds the pack. A held withdraw
     * never rallies either: the bus latched the feet to the retreat, so
     * the march home owns the frame (Zeal_v_Zeal--2 f249-275 flap).
     */
    private def rallyOutlier(
      unit: FriendlyUnitInfo,
      combat: Combat,
      liveContact: Boolean,
      movedRecently: Boolean,
      outgunsBadly: Boolean,
      armedNear: Boolean): Boolean = {
      // No pack to rally to (owner order, Drag_v_Zeal lone-hull endgame):
      // a hull with no living warrior mates holds its own pixel as
      // "home" and statues there instead of fighting - the duel, the
      // chase and the march below own those frames instead.
      val hasMates = unit.squad.exists(_.units.exists(o => o.id != unit.id && o.alive && o.unitClass.isWarrior))
      if (Protoss.HighTemplar(unit) || Protoss.Observer(unit) || ! hasMates || ! Tactic.Squads.MarchOrders.outlierStandsDown(unit) ||
        EngageAdvance.outlierRallyStandsDown(MotionVerdict.held(unit.id, With.frame))) return false

      unit.agent.act("RallyingToPack")
      val home = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
      // Arrived holds break on live contact (owner order): walk
      // through home instead of stopping three tiles out under fire.
      if (unit.pixelDistanceCenter(home) > 3 * 32 || ! EngageAdvance.shouldHoldOnArrival(liveContact, movedRecently, outgunsBadly, armedNear)) {
        unit.agent.forceTo(home)
        combat.maneuvers.move()
      } else {
        Commander.hold(unit)
      }

      true
    }

    /**
     * Brace under threat (owner order, 1Drag_v_1Zeal): closing on a foe
     * that faces us or holds us targeted donates the exchange - the foe
     * hits us either way, so the hull braces instead of marching into
     * it. Ranged warriors only (blades must close), never retreating,
     * never into a one-touch donation, never in contact (the duel owns
     * contact frames).
     */
    private def braceUnderThreat(
      unit: FriendlyUnitInfo,
      combat: Combat,
      foe: Option[UnitInfo],
      liveContact: Boolean,
      forcedWindow: Boolean): Boolean = {
      val closingOnFoe = foe.exists(f => unit.speedApproaching(f.pixel) > 0)
      val displaced = unit.pixel != unit.previousPixel(2)
      val foeFacingUs = foe.exists(f => FacingAway.facingUs(f.angleRadians, f.pixel.radiansTo(unit.pixel)))
      val foeTargetingUs = foe.exists(f => f.orderTarget.contains(unit) || f.target.contains(unit))
      val foeClosingOnUs = foe.exists(f => f.speedApproaching(unit.pixel) > 0)
      val braceFires = unit.unitClass.isWarrior && ! unit.unitClass.melee && ! combat.shouldRetreat &&
        ! EngagePipeline.oneTouchVeto(unit, foe) &&
        EngageAdvance.entersBrace(closingOnFoe, displaced, foeFacingUs, foeTargetingUs, foeClosingOnUs, liveContact)
      val braceReleases = EngageAdvance.releasesBrace(foeFacingUs, foeTargetingUs, foeClosingOnUs, liveContact, forcedWindow, combat.shouldRetreat)
      if ( ! braceLatch(unit.id, braceFires, braceReleases)) return false

      Debugging.Probe.note("Brace", unit.id,
        s"closing=$closingOnFoe displaced=$displaced facing=$foeFacingUs targeting=$foeTargetingUs foeClosing=$foeClosingOnUs")
      Commander.hold(unit)

      true
    }

    private def drillOrChase(
      unit: FriendlyUnitInfo,
      combat: Combat,
      foe: Option[UnitInfo],
      liveContact: Boolean,
      movedRecently: Boolean,
      outgunsBadly: Boolean,
      armedNear: Boolean): Boolean = {
      if (Tactic.Squads.MarchOrders.isDrilling(unit)) {
        unit.squadIntent.terminus match {
          case Some(goal) if unit.pixelDistanceCenter(goal) > 3 * 32 =>
            unit.agent.forceTo(goal)
            combat.maneuvers.move()
          // Arrived holds break on live contact (owner order): a hull
          // that reached its drill slot keeps marching at the terminus
          // instead of standing on HoldPosition while lings chew it.
          case _ if EngageAdvance.shouldHoldOnArrival(liveContact, movedRecently, outgunsBadly, armedNear) =>
            Commander.hold(unit)
          case _ =>
            combat.maneuvers.move()
        }
      } else {
        // Visible chase (owner order, UMS maps): targetless with a
        // visible enemy, walk the nearest one down instead of marching
        // at the squad goal - the duel declined, the dress does not
        // own the frame. Lone hulls chase even designated (owner order,
        // Drag_v_Zeal lone-hull endgame): a stale pick on a dead or
        // distant victim must not park the last hull while live foes
        // stand in sight - the pack-focus doctrine needs a pack.
        val mateless = unit.unitClass.isWarrior && ! unit.squad.exists(_.units.exists(o =>
          o.id != unit.id && o.alive && o.unitClass.isWarrior))
        foe match {
          case Some(victim) if EngageAdvance.shouldChaseVisible(
            umsMode = With.umsMode,
            isWarrior = unit.unitClass.isWarrior,
            hasTarget = unit.agent.toAttack.isDefined,
            hasVisibleEnemy = true,
            dressEligible = ApproachEnemyFormation.eligible(unit, combat),
            retreating = combat.shouldRetreat) ||
            (mateless && ! combat.shouldRetreat) =>
            unit.agent.act("ChaseVisible")
            Commander.attackMove(unit, victim.pixel)
          case _ =>
            combat.maneuvers.move()
        }
      }

      true
    }

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      Debugging.Probe.note("Gate", unit.id, s"advance=$advance prey=${preyDrive(unit)} consensus=${combat.fightConsensus} home=${unit.squadIntent.marchHome} commit=${unit.agent.commit}")
      // Drill owns the march gait (owner order): while the squad forms,
      // walk the march's own terminus through a fresh force - it beats
      // formation slots that would otherwise drag the line at the enemy.
      // Hold in place on arrival, so no arrived-sleep keeps a stale spawn
      // attack-move alive.
      // A loaded gun with a truly hittable designated victim never
      // march-moves: the move resets the firing solution on every
      // consensus-off frame and the volley never lands (BetaStar:
      // StandAndFire/March flap till death). Truly means geometrically
      // designated (shared vintage with the volley gate below): a grid
      // blip past the epsilon parked hulls in silence, holding a march
      // for a volley the gun could not speak (Dragoons_v_Zealots
      // stuck-211f). On the line the hull closes instead.
      // The duel owns the frame instead - it holds or fires, never walks.
      // A blade with masonry hittable never march-moves either: its only
      // play against buildings is contact, so marching to a slot donates
      // while the hold below waits for a cooldown that never comes (PvZ:
      // StandAndFire/March flap at zero tiles). Retreating hulls keep the
      // march home; non-warriors keep walking.
      // Duel owns contact (owner order, AdvanceGate/ForceAttack flap):
      // one vintage for every leg below, so the force, the march and
      // the aiming hold never disagree about who owns a contact frame.
      // Written once per frame by the snapshot (rule 11), read here.
      val aimingVolley = unit.unitClass.isWarrior && ! combat.shouldRetreat &&
        VolleyHold.shouldVolley(retreating = false, unit.cooldownLeft, combat.designatedInRange) &&
        ! EngagePipeline.oneTouchVeto(unit, combat.target) &&
        ! EngageAdvance.duelOwnsContact(combat.foeNearContact)
      val meleeStatic = unit.unitClass.melee && ! combat.shouldRetreat && Maff.minBy(unit.matchups.targetsInRange)(
        _.pixelDistanceEdge(unit)).exists(_.unitClass.isBuilding)
      // Close-vetoed advance (owner order, Dragoons_v_Zealots): the duel
      // wants to close but the squad state vetoes Close (still forming) -
      // the march owns the approach instead of standing the duel down,
      // or nobody ever closes and the frame rots on a stale order
      // (pred=Move with an unclaimed dispatch, Move>- in the shadow).
      val duelCannotClose = advance && ! Tactic.Squads.Decisions.SquadState.allows(unit, EngagePipeline.CloseDuelStage.name)
      // Live contact (visible mobile warriors): arrived holds break on
      // it - standing on HoldPosition while lings chew the hull donates
      // it (DEATHWATCH f12/f29 holds with AttackUnit f15+). Statics and
      // ghosts keep today's holds; the duel takes over on release.
      val liveContact = unit.matchups.targetsInRange.exists(t => t.visible && ! t.unitClass.isStaticDefense) ||
        unit.matchups.threatsInRange.exists(t => t.visible && ! t.unitClass.isStaticDefense)
      // Recent motion (owner order): a hull that has not moved for two
      // frames is never parked on Hold - the march owns the feet instead.
      // Immobile hulls keep today's hold: the gate is about feet that
      // could walk.
      val movedRecently = ! unit.canMove || unit.pixel != unit.previousPixel(2)
      // Outgun release (owner order): at +150% local skim the line walks
      // instead of posing, and with no armed enemy inside fifteen tiles
      // there is nothing to brace for - the march owns the feet.
      val (usSkim, foeSkim) = unit.combatForecast
        .map(battle => (battle.us.skimStrengthTotal, battle.enemy.skimStrengthTotal))
        .getOrElse((0.0, 0.0))
      val outgunsBadly = EngageAdvance.outgunsBadly(usSkim, foeSkim)
      val armedNear = unit.matchups.enemiesCanAttackUs(15.0).nonEmpty
      if (EngageAdvance.claimsForcedApproach(advance, duelCannotClose, preyDrive(unit), aimingVolley, meleeStatic)) {
        if (rallyOutlier(unit, combat, liveContact, movedRecently, outgunsBadly, armedNear)) return UnitControl.Claimed

        // The forced attack left the march (owner order, unit-state
        // dispatch): ForceAttack is a fight leg now, dueling in the
        // Close phase below. The march reads the same single vintage
        // the snapshot wrote - the window below releases the brace
        // like the old leg did, so no stale brace fires behind it.
        val foe = Maff.minBy(unit.matchups.enemies.view.filter(e =>
          e.alive && e.visible && e.unitClass.isWarrior))(unit.pixelDistanceEdge(_))
        if (braceUnderThreat(unit, combat, foe, liveContact, combat.forcedDuel)) return UnitControl.Claimed

        // Duel owns contact (owner order, AdvanceGate/ForceAttack flap):
        // the march legs below stand down - marching a slot or terminus
        // through contact while the duel abstains only trades the frame
        // back and forth. The forced window lives in the Close phase
        // now, on the same vintage, so contact still closes through it.
        if (EngageAdvance.duelOwnsContact(combat.foeNearContact)) return UnitControl.Declined

        drillOrChase(unit, combat, foe, liveContact, movedRecently, outgunsBadly, armedNear)

        UnitControl.Claimed
      } else UnitControl.Declined
    }
  }

  /**
   * Zealot leash (fourth claim): a Zealot never operates past 5.5 tiles
   * from our Dragoons - a lone charge into their guns while ours fall
   * back is a donation, not pressure. Only blades; scouts, committed
   * rushers, suicides and yolo pushes keep their explicit orders, and
   * with no Dragoons mustered there is nothing to leash to.
   */
  object ZealotLeashStage extends BehaviorStage("ZealotLeash", DispatchBand.Medium, UnitIntentionReason.Formation) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(ZealotLeashBehavior.run(unit, combat))
  }

  /**
   * Cluster cohesion (fifth claim): a warrior moving without a victim,
   * neither retreating nor cooling under fire, never drifts past
   * fourteen tiles from its cluster's centroid. Warriors only; the
   * explicit orders, the battle state and the contact exemptions gate
   * below.
   */
  object ClusterRejoinStage extends BehaviorStage("ClusterRejoin", DispatchBand.Medium, UnitIntentionReason.Formation) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.LineArmy
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
      unit.unitClass.isWarrior && ! unit.loaded

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(ClusterRejoinBehavior.run(unit, combat))
  }

  object PushDuelStage extends BehaviorStage("Push", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Grounded hulls only: fliers dance instead of pushing, and the push
    // itself owns mobility - the gate never decides movement.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = ! unit.flying

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      if ( ! combat.pushThrough) UnitControl.Declined else { PushBehavior.run(unit, combat); UnitControl.Claimed }
    }
  }

  object ScavengeDuelStage extends BehaviorStage("Scavenge", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull the technique assigns: the scavenger check lives in the
    // technique vote, the gate only runs what it is given.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      if ( ! combat.techniqueIs(Scavenge)) UnitControl.Declined else { ScavengeBehavior.run(unit, combat); UnitControl.Claimed }
    }
  }

  /**
   * Formation (second claim): a warrior the duel sends to fight with
   * nothing hittable and no contact dresses the line instead of
   * attack-moving - slots when scattered, hold when slotted, creep
   * when dressed with a target past the gun. Fires before Charge so the
   * hold owns outranged frames and the charge only sees duels.
   */
  object FormationDuelStage extends BehaviorStage("Formation", DispatchBand.Medium, UnitIntentionReason.Formation) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull may form: the behavior gates the how below.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(ApproachEnemyFormation.run(unit, combat))
  }

  /**
   * Loaded volley first (owner order, FightFlow SHOOT): a loaded gun
   * with the designated victim truly in range holds instead of
   * charging, kiting or pushing - volleys fire from the line, feet
   * stay out of it. Cooling guns, retreating hulls and victimless
   * frames keep the legs below. Non-dancers only: Wraiths and Mutalisks
   * dance through SuperKite instead of planting.
   */
  object VolleyDuelStage extends BehaviorStage("Volley", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull may plant except the dancers: their air dance owns the
    // frame through SuperKite instead.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = ! unit.isAny(Terran.Wraith, Zerg.Mutalisk)

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      // Stand and shoot (owner order): a loaded gun with the designated
      // victim truly in range holds instead of charging or pushing -
      // volleys fire from the line, feet stay out of it. Cooling guns,
      // retreating hulls and victimless frames keep the old legs below.
      // Reads the shared vintage on Combat: the march gate above holds
      // for exactly the volleys this gate spends, never for grid blips.
      // Permission runs through the single gate (rule 11): vetoed
      // volleys (one-touch, blown slowlot margin) never reach the order.
      if (VolleyHold.isAllowedToVolley(
        retreating = combat.shouldRetreat,
        cooldownLeft = unit.cooldownLeft,
        designatedInRange = combat.designatedInRange,
        oneTouchVeto = EngagePipeline.oneTouchVeto(unit, combat.target),
        marginHold = combat.marginHold,
        crowdedHold = combat.crowdedHold)) {
        if (AttackIfReadyBehavior.run(unit, combat)) {
          return UnitControl.Claimed
        }

        Commander.hold(unit)

        return UnitControl.Claimed
      }

      UnitControl.Declined
    }
  }

  /**
   * Kite while cooling (owner order, FightFlow KITE): pressed hulls
   * yield ground instead of dying in place or donating the line.
   * Shares the Charge gate below minus the worth veto - the veto
   * assumes retreat answers, but the fight vote stands, so abstaining
   * donates the hull on a stale attack order (5Drag_v_Lings). The
   * worth veto keeps guarding the close below; the kite legs own the
   * frame here (loaded volleys plant, cooling hulls yield).
   */
  object KiteDuelStage extends BehaviorStage("Kite", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull may yield: the legs gate the how below.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  /**
   * Duel permission (owner order, one predicate for both halves of the old
   * Charge, shared through the Kite and Close stages): reach or a real
   * chase plus pack arrival, no outlier or drill stand-down, no screen
   * to hold - and nothing else. Answers only whether the duel may own
   * the frame, never whether it is worth billing: the worth verdict
   * lives in Close alone, while Kite answers it per hull through the
   * kite verdict. Returns the verdict plus the one-line breakdown the
   * gate notes sign when the duel stands the frame down.
   */
  def outerGate(unit: FriendlyUnitInfo, combat: Combat): (Boolean, String) = {
      // Lone blade chase (owner order, 1Drag_v_1Zeal): with no guns nearby
      // the duel is free, so a chased hull always enters -
      // otherwise the volley branch above declines healthy hulls while the
      // dance stands down for a kite that never comes, and the cooling
      // slide reaches contact instead.
      val profile = KiteProfiles.forUnit(unit)
      val gunsNear = unit.matchups.threats.exists(t =>
        t.likelyStillThere && t.canAttack(unit) && ! t.unitClass.melee &&
        unit.pixelDistanceEdge(t) * Maff.inv32 <= profile.chaseTiles)
      val meleeChase = unit.matchups.threatsInPixels(profile.chaseTiles * 32.0).exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
        ! FacingAway.dismissMelee(isMelee = true, FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(unit.pixel))))
      // A volley nobody wants still needs reach: without contact, a
      // hittable gun or a seen enemy inside formation range the duel
      // would charge across the map under auto-acquire - the march and
      // the formation own those frames instead.
      val noVolley = ! unit.matchups.wantsToVolley.contains(true) && KiteEngine.duelInReach(
        hasContact = unit.matchups.threatsInRange.nonEmpty,
        hasHittable = unit.matchups.targetsInRange.nonEmpty,
        seenNear = ApproachEnemyFormation.seenNearFoe(unit))
      val loneBlade = KiteEngine.loneBladeDuel(gunsNear, meleeChase, unit.unitClass.melee)
      // Blades never charge on sight alone (owner order, 4+3Zeal): the
      // whole outer gate bows to the pack arrival - own duel, pack
      // fight or a real chase. Sight-only approaches march through the
      // forming line instead of trickling in over it. Once anyone bites,
      // the pack joins together (a forming line that watches one hull
      // die alone donates the ball in detail instead).
      val bladeArrival = ! unit.unitClass.melee || CombatDistances.meleeArrivesWithPack(
        hasHittable      = unit.matchups.targetsInRange.nonEmpty,
        hasContact       = unit.matchups.threatsInRange.nonEmpty,
        squadEngagedUpon = combat.squadEngagedUpon,
        squadEngagingOn  = combat.squadEngagingOn) || combat.shouldChase
      // Outlier rally (owner order): a hull far ahead of its pack that
      // is already fighting while the pack's heart is still clean
      // rejoins the centroid instead of charging alone - the march leg
      // walks it home, the duel stands down here. Lone wolves duel as
      // before. Arrival hands back (owner order, DragZeal statue): a
      // hull already home fights instead of posing - the veto lifts
      // and the terminal below stands down, so the duel owns arrived
      // frames and the rally only walks the genuinely displaced.
      // One shared predicate (the march leg, the brawl and the
      // terminal read the same arrival), so nobody disagrees about
      // who rallies.
      val home = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
      val outlier = Tactic.Squads.MarchOrders.outlierStandsDown(unit) &&
        unit.pixelDistanceCenter(home) > 3 * 32
      // Forced drill (owner order): while the window runs nobody charges,
      // no matter what - not on sight, not on contact, not for the pack.
      // The bitten vanguard rallies home through the outlier leg above
      // while the line proves itself; the whole pack joins once the drill
      // stands. Retreat still dissolves everything through its own verdict.
      val forced = unit.squad.exists(squad => SquadState.formForced(squad, With.frame))
      // Dragoon screen (owner order, mirror of the Zealot leash): guns
      // never enter contact before the blades - bladeArrival is
      // vacuously true for ranged hulls, so without this the dragoons
      // out-march their zealots and meet the enemy alone, convex
      // instead of concave. Holds only the approach: contact, hittable
      // guns and a joined pack stay free.
      val screened = Tactic.Squads.MarchOrders.dragoonScreenHolds(unit)
      val (safe, safetyWhy) = safetyClear(bladeArrival, outlier, forced, screened)
      val verdict = (combat.distances.readyToApproachTarget || noVolley || profile.exemptFromVolley( unit.totalHealth) || combat.shouldChase || loneBlade) && safe

      (verdict, s"ready=${combat.distances.readyToApproachTarget} noVolley=$noVolley loneBlade=$loneBlade " + safetyWhy)
    }

    /**
     * Safety vetoes (one predicate, owner order): pack arrival, outlier
     * rally, forced drill and the dragoon screen - the formation-safety
     * half of the duel permission. Shared by the permission and the
     * verdict fallback below, so both read one vintage of who stands
     * down instead of disagreeing about it.
     */
    def safetyClear(bladeArrival: Boolean, outlier: Boolean, forced: Boolean, screened: Boolean): (Boolean, String) =
      (bladeArrival && ! outlier && ! forced && ! screened,
        s"arrival=$bladeArrival outlier=$outlier forced=$forced screened=$screened")

    /**
     * Safety read (one vintage for the fallback below): the same four
     * vetoes the permission reads, recomputed for a hull the
     * permission already stood down - blades still need the pack, the
     * rally, the drill and the screen still stand.
     */
    def safetyOf(unit: FriendlyUnitInfo, combat: Combat): (Boolean, String) = {
      val bladeArrival = ! unit.unitClass.melee || CombatDistances.meleeArrivesWithPack(
        hasHittable      = unit.matchups.targetsInRange.nonEmpty,
        hasContact       = unit.matchups.threatsInRange.nonEmpty,
        squadEngagedUpon = combat.squadEngagedUpon,
        squadEngagingOn  = combat.squadEngagingOn) || combat.shouldChase
      // Arrival hands back like the permission above: the fallback
      // recomputes the same vote, never a stricter one.
      val home = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
      safetyClear(
        bladeArrival,
        Tactic.Squads.MarchOrders.outlierStandsDown(unit) && unit.pixelDistanceCenter(home) > 3 * 32,
        unit.squad.exists(squad => SquadState.formForced(squad, With.frame)),
        Tactic.Squads.MarchOrders.dragoonScreenHolds(unit))
    }

    /**
     * Verdict claim (pure flags for the suite, owner order, ZDZD): an
     * open permission always claims; a closed one still claims when
     * the shipped kite verdict says yield and no safety veto stands -
     * the gate never vetoes what the verdict orders. Safety stays
     * absolute: a vetoed hull never claims, verdict or not.
     */
    def claimsOnVerdict(permissionOpen: Boolean, verdictWantsKite: Boolean, safetyClear: Boolean): Boolean =
      permissionOpen || (verdictWantsKite && safetyClear)

    /**
     * Close permission (owner order, 4+3Zeal): the duel gate plus the
     * closing designated duel - a designated foe inside the chase band
     * while the gap shrinks is a meeting engagement the duel owns,
     * never the march. Same vintage as the verdict above, so the gate
     * never disagrees with itself. Kite keeps the unextended gate -
     * this branch is the duel closing, never yielding.
     */
    def closeGate(unit: FriendlyUnitInfo, combat: Combat): (Boolean, String) = {
      val (open, why) = outerGate(unit, combat)
      if (open) return (true, why)

      val target = combat.target
      val closing = target.exists(t =>
        EngageAdvance.closesDesignated(
          hasDesignated = true,
          beyondTiles = unit.pixelsToGetInRange(t) * Maff.inv32,
          chaseTiles = KiteProfiles.forUnit(unit).chaseTiles,
          closingTilesPerFrame = (t.speedApproaching(unit.pixel) + unit.speedApproaching(t.pixel)) * Maff.inv32))
      (closing, if (closing) why + " closingDesignated" else why)
    }

    /**
     * Duel worth (owner order, moved verbatim from the old shared gate):
     * a duel that bills more than the hull is a donation, never
     * pressure - three guns focus one hull down while eight split over
     * eight trade evenly. Joined packmates draw fire, so the verdict
     * reads the pack, never the lone hull. Buildings keep their own
     * doctrines (static pushes, sieges). Binds Close absolutely; Kite
     * answers it per hull through the kite verdict instead. The victim
     * is explicit: the charge bills the designated pick, the forced
     * attack bills the victim it closes - worth against any other hull
     * answers the wrong question.
     */
    def tradeWorth(unit: FriendlyUnitInfo, combat: Combat, target: Option[UnitInfo]): Boolean = {
      val profile = KiteProfiles.forUnit(unit)
      target.forall(t =>
        t.unitClass.isBuilding || TradeSense.worthDuel(
          myHp = unit.totalHealth.toDouble,
          targetHp = t.totalHealth.toDouble,
          myDps = unit.dpfOnNextHitAgainst(t),
          enemyDpsOnMe = unit.matchups.threats.view.filter(g =>
            g.likelyStillThere && g.visible && g.canAttack(unit) &&
              unit.pixelDistanceEdge(g) <= g.pixelRangeAgainst(unit) + profile.chaseTiles * 32.0)
            .map(_.dpfOnNextHitAgainst(unit)).sum,
          ourEngaged = 1 + unit.squad.map(_.units.count(o =>
            o.id != unit.id && o.alive && o.unitClass.isWarrior &&
              (o.matchups.engagedUpon ||
                o.pixelDistanceCenter(t.pixel) <= profile.chaseTiles * 32.0))).getOrElse(0)))
    }

    /**
     * Kite permission (owner order, 2DragUpg_v_3HydraUpg): the duel gate
     * plus the cooldown kite - a PvZ dragoon with a long-empty gun under
     * chase-band press may always yield, even out of reach with a
     * sleeping gun (the approach owns those frames, never the duel).
     * Same kernel the verdict reads, so the gate never vetoes what the
     * verdict orders. Close keeps the unextended gate below.
     */
    def kiteGate(unit: FriendlyUnitInfo, combat: Combat): (Boolean, String) = {
      val (open, why) = outerGate(unit, combat)
      if (open) return (true, why)

      val profile = KiteProfiles.forUnit(unit)
      val dragoon = KiteProfiles.asDragoon(profile)
      if ( ! Protoss.Dragoon(unit) || unit.cooldownLeft < dragoon.pvzKiteCooldownFrames) return (false, why)

      val foeWarriors = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
      val scope = DuelScope.read(
        With.enemies.exists(_.isZerg),
        With.enemies.exists(_.isTerran),
        foeWarriors.exists(_.unitClass.isZerg),
        foeWarriors.exists(u => Protoss.Dragoon(u) || Protoss.Zealot(u)))
      val chasePx = profile.chaseTiles * 32.0
      val target = combat.target
      val yields = KiteEngine.yieldsCooldownGun(
        dragoon,
        isDragoon = true,
        scope.zergRules,
        unit.matchups.targetNearest.nonEmpty,
        unit.cooldownLeft,
        target.exists(Zerg.Scourge),
        target.exists(t => ! t.unitClass.isBuilding && unit.pixelRangeAgainst(t) < t.pixelRangeAgainst(unit)),
        fullyHealthy = KiteEngine.isFullyHealthy(unit.shieldWound, unit.hitPoints, unit.unitClass.maxHitPoints, dragoon.zergShieldWound),
        foeClose = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(_.likelyStillThere),
        unit.matchups.targetNearest.exists(_.unitClass.isBuilding),
        unit.matchups.threatsInPixels(chasePx).exists(t =>
          t.likelyStillThere && t.unitClass.melee &&
            ! FacingAway.dismissMelee(isMelee = true, FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(unit.pixel)))),
        unit.matchups.threatsInPixels(chasePx).exists(t =>
          t.likelyStillThere && Zerg.Hydralisk(t)),
        unit.matchups.threats.exists(t =>
          t.likelyStillThere && t.canAttack(unit) && ! t.unitClass.melee &&
            unit.pixelDistanceEdge(t) * Maff.inv32 <= profile.chaseTiles),
        unit.totalHealth)
      (yields, if (yields) why + " cooldownKite" else why)
    }

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      val (open, why) = kiteGate(unit, combat)
      // Cooldown-kite allow (change-only): the duel gate would have
      // stood the frame down, the PvZ bar opens it instead - visible
      // so batches can count how often the bar owns the entry.
      if (open && why.contains("cooldownKite")) Debugging.Probe.note("KiteGate", unit.id, "open " + why)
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
        val (safe, safetyWhy) = safetyOf(unit, combat)
        val verdictClaim = claimsOnVerdict(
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

  /**
   * Close (owner order, FightFlow CLOSE): with the line dressed and no
   * kite owned, a duel worth billing closes - chase, break or charge
   * through the shared maneuvers. The worth veto binds here absolutely:
   * charging outnumbered donates the hull, and the kite above already
   * owns every withdrawal. A retreating hull never closes; its frame
   * belongs to the march home through the retreat verdict below.
   */
  object CloseDuelStage extends BehaviorStage("Close", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull may close: the gate below decides, never the kind.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      val (open, why) = KiteDuelStage.closeGate(unit, combat)
      if ( ! EngageAdvance.closesWhileCooling(unit.unitClass.melee, unit.cooldownLeft)) {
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
      } else if ( ! KiteDuelStage.tradeWorth(unit, combat, combat.target)) {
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

  /**
   * Forced attack (owner order, unit-state dispatch): the fight's last
   * word on the approach - a healthy warrior with a hittable victim
   * inside the forced band attacks instead of marching sideways to a
   * slot or terminus. Closing the last tiles deliberately starts the
   * firing solution; a march move only sidesteps it. A fight leg, never
   * a march leg: it fires only where the march releases the approach
   * (no duel advance, or Close squad-vetoed while the duel advances),
   * on the single forced-duel vintage the snapshot wrote - the window
   * the state, the brace and the old march leg all read. Releases the
   * shared brace like the old leg did, so no stale brace fires behind
   * a forced attack. Last in the Close phase: every duel close above
   * already declined, the march below never sees the frame.
   */
  object ForcedAttackDuelStage extends BehaviorStage("ForceAttack", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull may force: the window gates the how below, never the kind.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      val duelCannotClose = advance && ! Tactic.Squads.Decisions.SquadState.allows(unit, CloseDuelStage.name)
      val aimingVolley = unit.unitClass.isWarrior && ! combat.shouldRetreat &&
        VolleyHold.shouldVolley(retreating = false, unit.cooldownLeft, combat.designatedInRange) &&
        ! EngageAdvance.duelOwnsContact(combat.foeNearContact) &&
        ! EngagePipeline.oneTouchVeto(unit, combat.target)
      val meleeStatic = unit.unitClass.melee && ! combat.shouldRetreat && Maff.minBy(unit.matchups.targetsInRange)(
        _.pixelDistanceEdge(unit)).exists(_.unitClass.isBuilding)
      if ( ! EngageAdvance.claimsForcedApproach(advance, duelCannotClose, preyDrive(unit), aimingVolley, meleeStatic)) return UnitControl.Declined
      if ( ! combat.forcedDuel || combat.forcedVictim.isEmpty) return UnitControl.Declined
      // Worth binds blades absolutely (owner order, ZealDrag_v_ZealDrag):
      // a melee hull forcing a kiting gun walks into fire it cannot
      // answer - the duel owns its no, like the Close charge below.
      // Ranged hulls keep forcing without it: the window starts their
      // firing solution, the volley gates judge the rest. Change-only.
      if (unit.unitClass.melee && ! KiteDuelStage.tradeWorth(unit, combat, combat.forcedVictim)) {
        Debugging.Probe.note("CloseGate", unit.id, "force worth=false")

        return UnitControl.Declined
      }

      braceLatch(unit.id, fires = false, releases = true)

      unit.agent.act("ForceAttack")
      // Raw order when the gun is already hot: walking the last tile as
      // part of the attack order starts the windup at once instead of
      // move-cancelling it one frame later. Cooling guns keep the
      // deliberate close-in: walking in early only donates contact.
      Commander.attack(unit, combat.forcedVictim.get, skipCloseIn = unit.readyForAttackOrder(combat.forcedVictim.get))

      UnitControl.Claimed
    }
  }

  /**
   * Terminal: claim value moot, nothing follows. Any hull the duel
   * leaves behind cools down through it. The old HoldLine advancer is
   * gone, merged into the Formation governor: one line, one stepper.
   */
  object CoolingSlideDuelStage extends BehaviorStage("CoolingSlide", DispatchBand.Low, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull the duel leaves behind cools down through here: the
    // terminal claims for everyone, the maneuver handles the rest.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      // CoolingSlide stands down vs Zerg (owner order): the slide is
      // kill-switched anyway, and the empty terminal claim only signs
      // the name over an abstaining duel - in PvZ that label hid the
      // real Abuse-Retreat dither for hundreds of frames. Decline
      // outright so the chain shows who owns the frame instead.
      if (With.enemies.exists(_.isZerg)) return UnitControl.Declined
      // ... and vs Terran (owner order): same empty claim, same story -
      // the forward/back march of dragoons under shells belongs to the
      // advance-vs-rally flap and the abstaining duel, never to a slide
      // that issues nothing. The chain names the owners instead.
      if (With.enemies.exists(_.isTerran)) return UnitControl.Declined
      // Outlier rally (owner order): the march sent this hull home to
      // the pack - far ahead fighting alone while the pack's heart is
      // still clean. Brawl and Charge stood down above, so the terminal
      // walks home to the pack centroid instead of sliding at the
      // target: sliding fights alone and splits the army in half,
      // rallying reforms the line. Arrival hands back (owner order,
      // DragZeal statue): an arrived hull falls through to the legs
      // below instead of holding - the hold posed it under fire while
      // the duel above had already stood down for it. Templars never
      // rally: the escort owns their feet (march side), so the duel
      // stands down instead of yo-yoing home against it.
      if ( ! Protoss.HighTemplar(unit) && Tactic.Squads.MarchOrders.outlierStandsDown(unit) &&
        unit.pixelDistanceCenter(unit.squad.map(_.centroidGround).getOrElse(unit.pixel)) > 3 * 32) {
        unit.agent.act("RallyingToPack")
        val home = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
        // The outer arrival guard owns the handover: a leg that runs
        // always walks - the hold below only stood arrived hulls down.
        unit.agent.forceTo(home)
        combat.maneuvers.move()

        return UnitControl.Claimed
      }

      if (SuicideEngageBehavior.run(unit) || IdleEngageBehavior.run(unit) || CoolingSlideBehavior.run(unit, combat)) UnitControl.Claimed
      else UnitControl.Declined
    }
  }

  /**
   * Helpless prey, unit-level read for the engage gate and the formation
   * break below: workers-only contacts, or a three-to-one local skim
   * from the forecast the dressing already trusts.
   */
  private[Decisioning] def preyDrive(unit: FriendlyUnitInfo): Boolean = {
    val targets = unit.matchups.targets
    val workersOnly = targets.nonEmpty && targets.forall(_.unitClass.isWorker)
    val (usSkim, foeSkim) = unit.combatForecast
      .map(battle => (battle.us.skimStrengthTotal, battle.enemy.skimStrengthTotal))
      .getOrElse((0.0, 0.0))

    PreyDrive.shouldHunt(workersOnly, usSkim, foeSkim)
  }

  /**
   * One-touch veto (owner order, watched game): below eighteen total HP
   * a zealot volley kills - a one-touch hull never plants the Shoot
   * phase, the kite owns the frame instead. One home for every plant
   * gate (volley stage, advance pre-read), same vintage as the duel's
   * snapshot: scope off the field, melee gap off live threats.
   */
  private[Decisioning] def oneTouchVeto(unit: FriendlyUnitInfo, target: Option[UnitInfo]): Boolean = {
    val foeWarriors = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
    val scope = DuelScope.read(
      With.enemies.exists(_.isZerg),
      With.enemies.exists(_.isTerran),
      foeWarriors.exists(_.unitClass.isZerg),
      foeWarriors.exists(u => Protoss.Dragoon(u) || Protoss.Zealot(u)))
    val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val finisher = target.exists(t => KiteEngine.finisherKills(t.totalHealth, unit.damageOnNextHitAgainst(t)))

    ! finisher && KiteEngine.kitesOneTouch(scope.zergRules || scope.pvpRules, unit.totalHealth, unit.cooldownLeft, nearestMeleeTiles)
  }
}
