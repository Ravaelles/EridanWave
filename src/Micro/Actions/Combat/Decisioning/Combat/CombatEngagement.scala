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
import Micro.Actions.Combat.Decisioning.Combat.Kite.{KiteAwayBehavior, TankHoldBehavior, TankHugBehavior}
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
 * stage fights in. Pinned by EngageDispatchOrderSuite. Every expression
 * below is the old ladder line verbatim - the lists change the shape,
 * never the behavior.
 */
private[Decisioning] object EngagePipeline {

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
      if (ApproachEnemyFormation.eligible(unit, combat)) UnitControl.Declined
      else UnitControl.claimedIf(HuntBehavior.run(unit))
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
     * Brace latch (owner order, 1Drag_v_1Zeal): a stop reads as no closing,
     * so an unlatched brace gate would flap march/hold every other frame -
     * hold once, hold through the threat, release when it ends.
     */
    private val braceLatch = new Utilities.Latch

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
      if (Protoss.HighTemplar(unit) || Protoss.Observer(unit) || ! Tactic.Squads.MarchOrders.outlierStandsDown(unit) ||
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
     * Forced attack window (owner order, 1Drag_v_1Zeal): within a tile
     * of attack range the hull attacks its nearest victim instead of
     * marching sideways to a slot or terminus - closing the last tile
     * deliberately starts the firing solution. Warriors only, never
     * retreating, never into a one-touch donation (the kite owns
     * dying hulls, the finisher bypass stays).
     */
    private def forceAttack(unit: FriendlyUnitInfo, combat: Combat, forcedVictim: Option[UnitInfo], forcedWindow: Boolean): Boolean = {
      if ( ! forcedWindow) return false

      braceLatch(unit.id, fires = false, releases = true)

      unit.agent.act("ForceAttack")
      Commander.attack(unit, forcedVictim.get)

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
        // own the frame.
        foe match {
          case Some(victim) if EngageAdvance.shouldChaseVisible(
            umsMode = With.umsMode,
            isWarrior = unit.unitClass.isWarrior,
            hasTarget = unit.agent.toAttack.isDefined,
            hasVisibleEnemy = true,
            dressEligible = ApproachEnemyFormation.eligible(unit, combat),
            retreating = combat.shouldRetreat) =>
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
      val aimingVolley = unit.unitClass.isWarrior && ! combat.shouldRetreat &&
        VolleyHold.shouldVolley(retreating = false, unit.cooldownLeft, combat.designatedInRange) &&
        ! EngagePipeline.oneTouchVeto(unit, combat.target)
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
      if ((! advance || duelCannotClose) && ! preyDrive(unit) && ! aimingVolley && ! meleeStatic) {
        if (rallyOutlier(unit, combat, liveContact, movedRecently, outgunsBadly, armedNear)) return UnitControl.Claimed

        // Forced attack window (owner order, 1Drag_v_1Zeal): within a tile
        // of attack range the hull attacks its nearest victim instead of
        // marching sideways to a slot or terminus - closing the last tile
        // deliberately starts the firing solution. Warriors only, never
        // retreating, never into a one-touch donation (the kite owns
        // dying hulls, the finisher bypass stays).
        val foe = Maff.minBy(unit.matchups.enemies.view.filter(e =>
          e.alive && e.visible && e.unitClass.isWarrior))(unit.pixelDistanceEdge(_))
        val forcedVictim = Maff.minBy(unit.matchups.targets.view.filter(t =>
          t.alive && t.visible && t.unitClass.isWarrior && unit.canAttack(t)))(
          unit.pixelDistanceEdge(_))
        val forcedWindow = forcedVictim.isDefined &&
          EngageAdvance.forcesAttackWindow(
            forcedVictim.map(v => unit.pixelsToGetInRange(v) * Maff.inv32).getOrElse(Double.PositiveInfinity),
            unit.totalHealth) &&
          unit.unitClass.isWarrior && ! combat.shouldRetreat &&
          ! EngagePipeline.oneTouchVeto(unit, forcedVictim)
        if (forceAttack(unit, combat, forcedVictim, forcedWindow)) return UnitControl.Claimed

        if (braceUnderThreat(unit, combat, foe, liveContact, forcedWindow)) return UnitControl.Claimed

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
      if (VolleyHold.shouldVolley(retreating = combat.shouldRetreat, unit.cooldownLeft, combat.designatedInRange) &&
        ! EngagePipeline.oneTouchVeto(unit, combat.target)) {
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
      // before. One shared predicate (the march leg, the brawl and the
      // terminal read the same), so nobody disagrees about who rallies.
      val outlier = Tactic.Squads.MarchOrders.outlierStandsDown(unit)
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
      safetyClear(
        bladeArrival,
        Tactic.Squads.MarchOrders.outlierStandsDown(unit),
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
     * Duel worth (owner order, moved verbatim from the old shared gate):
     * a duel that bills more than the hull is a donation, never
     * pressure - three guns focus one hull down while eight split over
     * eight trade evenly. Joined packmates draw fire, so the verdict
     * reads the pack, never the lone hull. Buildings keep their own
     * doctrines (static pushes, sieges). Binds Close absolutely; Kite
     * answers it per hull through the kite verdict instead.
     */
    def tradeWorth(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
      val profile = KiteProfiles.forUnit(unit)
      combat.target.forall(t =>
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
      val (open, why) = KiteDuelStage.outerGate(unit, combat)
      if ( ! open) {
        // Decline ledger (owner order, 5Drag_v_Lings): an abstaining duel
        // stands the hull down on a stale attack order while melee chews
        // it - name the veto so the trace shows who stood the frame down.
        // Change-only, like every other probe.
        Debugging.Probe.note("CloseGate", unit.id, why)
        UnitControl.Declined
      } else if ( ! KiteDuelStage.tradeWorth(unit, combat)) {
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
      // rallying reforms the line. The centroid is read live, never
      // from the march intent - the march leg gates on consensus the
      // duel does not share, but home is home either way. Standing fire
      // stays untouched - only feet obey here. Templars never rally:
      // the escort owns their feet (march side), so the duel stands
      // down instead of yo-yoing home against it.
      if ( ! Protoss.HighTemplar(unit) && Tactic.Squads.MarchOrders.outlierStandsDown(unit)) {
        unit.agent.act("RallyingToPack")
        val home = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
        if (unit.pixelDistanceCenter(home) > 3 * 32) {
          unit.agent.forceTo(home)
          combat.maneuvers.move()
        } else {
          Commander.hold(unit)
        }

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
    // Order-hinted dispatch (owner order): the kernel predicts, the
    // table walks from the hint with pre-gates first. The snapshot
    // doubles as the shadow input below, so prediction and tally read
    // one vintage.
    val snapshot = FightSnapshot.read(unit, combat)
    val predictedOrder = if (snapshot.dodgeNeeded) None else Some(DuelOrder.fromPhase(FightPhaseKernel.phaseFor(snapshot)))
    val (claimed, phase) = FightDispatcher.dispatch(unit, combat, techAdvance, advance, predictedOrder)
    val claimedOrder = phase.filter(_ != FightPhase.Dodge).map(DuelOrder.fromPhase)
    // Order shadow (observability only): the kernel's order against the
    // dispatch's - agreement is the healthy state, a mismatch pair names
    // the phase the kernel misreads. Survival reads as a gap on both
    // sides, never as an order.
    Debugging.OrderShadow.tally(
      predictedOrder.map(_.key).getOrElse("-"),
      claimedOrder.map(_.key).getOrElse("-"),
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
      val tailClaimed = guardBroken || Tactic.Squads.Decisions.SquadState.allows(unit, EngagePipeline.CoolingSlideDuelStage.name) && EngagePipeline.CoolingSlideDuelStage.shouldRun(unit, combat, advance).claimed
      if ( ! tailClaimed) {
        Debugging.Probe.note("Duel", unit.id, s"terminal-declined advance=$advance tech=${combat.technique}")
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
      // sleep is rhythm, never starvation.
      DuelStarvation.bump(unit.id, unit.unitClass.toString, claimed)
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
