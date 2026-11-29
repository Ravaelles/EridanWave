package Micro.Actions.Combat.Decisioning

import Debugging.DuelStarvation
import Debugging.HitsTaken
import Debugging.MotionMismatch
import Debugging.Probe
import Debugging.VolleyWaste
import Information.Battles.ArmyStrength
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Formation.{FormationHold, OverwhelminglyStronger}
import Micro.Actions.Combat.Decisioning.Techniques._
import Micro.Actions.UnitControl
import Micro.Actions.Combat.Decisioning.Kiting.{FacingAway, KiteEngine, KiteProfiles}
import Micro.Agency.Commander
import Micro.Agency.CommanderCore
import Micro.Agency.UnitIntentionReason
import Micro.Targeting.TradeSense
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.ClusterPosture
import Tactic.Squads.Decisions.MarchDress
import Tactic.Squads.Decisions.MotionVerdict
import Tactic.Squads.Decisions.RetreatVerdict
import Tactic.Squads.Decisions.SquadState
import Tactic.Squads.Decisions.SuicideMission
import Utilities.DispatchBand
import Utilities.Latch
import Utilities.?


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

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      Debugging.Probe.note("Gate", unit.id, s"advance=$advance prey=${preyDrive(unit)} consensus=${combat.fightConsensus} home=${unit.squadIntent.marchHome} commit=${unit.agent.commit}")
      // Drill owns the march gait (owner order): while the squad forms,
      // walk the march's own terminus through a fresh force - it beats
      // formation slots that would otherwise drag the line at the enemy.
      // Hold in place on arrival, so no arrived-sleep keeps a stale spawn
      // attack-move alive.
      // A loaded gun with something hittable never march-moves: the move
      // resets the firing solution on every consensus-off frame and the
      // volley never lands (BetaStar: StandAndFire/March flap till death).
      // The duel owns the frame instead - it holds or fires, never walks.
      // A blade with masonry hittable never march-moves either: its only
      // play against buildings is contact, so marching to a slot donates
      // while the hold below waits for a cooldown that never comes (PvZ:
      // StandAndFire/March flap at zero tiles). Retreating hulls keep the
      // march home; non-warriors keep walking.
      val aimingVolley = unit.unitClass.isWarrior && ! combat.shouldRetreat &&
        VolleyDiscipline.shouldVolley(retreating = false, unit.cooldownLeft, unit.matchups.targetsInRange.nonEmpty)
      val meleeStatic = unit.unitClass.melee && ! combat.shouldRetreat && Maff.minBy(unit.matchups.targetsInRange)(
        _.pixelDistanceEdge(unit)).exists(_.unitClass.isBuilding)
      if ( ! advance && ! preyDrive(unit) && ! aimingVolley && ! meleeStatic) {
        // Outlier rally first: a hull fighting alone ahead of a clean
        // pack walks home to the live centroid whatever the march voted
        // - same feet as the terminal below, so the gait never splits
        // the frame against it. Templars never rally: the escort owns
        // their feet outright (march side), so the duel stands down
        // instead of yo-yoing home against it.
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

        if (Tactic.Squads.MarchOrders.isDrilling(unit)) {
          unit.squadIntent.terminus match {
            case Some(goal) if unit.pixelDistanceCenter(goal) > 3 * 32 =>
              unit.agent.forceTo(goal)
              combat.maneuvers.move()
              UnitControl.Claimed
            case _ =>
              Commander.hold(unit)
              UnitControl.Claimed
          }
        } else {
          combat.maneuvers.move()
          UnitControl.Claimed
        }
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

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(ZealotLeashBehavior.run(unit))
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

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(ClusterRejoinBehavior.run(unit, combat))
  }

  object PushDuelStage extends BehaviorStage("Push", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Grounded hulls only: fliers dance instead of pushing, and the push
    // itself owns mobility - the gate never decides movement.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = ! unit.flying

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      if ( ! combat.pushThrough) UnitControl.Declined else { PushBehavior.run(unit, combat); UnitControl.Claimed }
    }
  }

  object ScavengeDuelStage extends BehaviorStage("Scavenge", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull the technique assigns: the scavenger check lives in the
    // technique vote, the gate only runs what it is given.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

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

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      // Stand and shoot (owner order): a loaded gun with the designated
      // victim truly in range holds instead of charging or pushing -
      // volleys fire from the line, feet stay out of it. Cooling guns,
      // retreating hulls and victimless frames keep the old legs below.
      val designatedInRange = combat.target.exists(t =>
        unit.inRangeToAttack(t) && VolleyDiscipline.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))
      if (VolleyDiscipline.shouldVolley(retreating = combat.shouldRetreat, unit.cooldownLeft, designatedInRange)) {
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
   * Shared close/kite gate (one predicate for both halves of the old
   * Charge, shared through the Kite stage): reach or a real chase plus pack
   * arrival, no outlier or drill stand-down, no screen to hold - and a
   * duel worth billing. The kite half may bypass the worth veto for
   * pressed PvZ dragoons (the veto assumes retreat answers, but the
   * fight vote stands, so abstaining donates the hull on a stale attack
   * order); the close half never does. Returns the verdict plus the
   * one-line breakdown the Close note signs when the duel stands the
   * frame down.
   */
  def outerGate(unit: FriendlyUnitInfo, combat: Combat, bypassWorth: Boolean): (Boolean, String) = {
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
      // Trade sense (owner order): a duel that bills more than the hull
      // is a donation, not pressure - three guns focus one hull down
      // while eight split over eight trade evenly. Joined packmates draw
      // fire, so the verdict reads the pack, never the lone hull.
      // Buildings keep their own doctrines (static pushes, sieges).
      val tradeWorth = combat.target.forall(t =>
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
      // PvZ swarm bypass (owner order, 5Drag_v_Lings): a dragoon the
      // swarm presses never stands the worth veto down - the veto
      // assumes retreat answers, but the fight vote stands, so
      // abstaining donates the hull on a stale attack order. The kite
      // legs own the frame instead (loaded volleys plant,
      // cooling hulls yield). Mirror duels keep the veto untouched, and
      // whole hulls without melee keep it too - same verdict as the
      // kite rule, same kernel. The press reads the same chase band
      // the kite legs read (cooling guns yield to closing blades,
      // wounded guns yield to closing hydras): a healthy cooling hull
      // with lings at five tiles is pressed even though no melee sits
      // inside two tiles yet - waiting for contact donates the surround.
      lazy val pvzSwarm = {
        val dragoon = KiteProfiles.asDragoon(profile)
        // Matchup reads units, never the lobby race alone (owner order,
        // ZealDrag_v_LingsHydra): UMS preplaces Zerg warriors under
        // Terran players and lists a Protoss race with no Protoss
        // warriors - a race-only read sees PvP while the duel is PvZ,
        // so the swarm press never fires and the worth veto stands
        // healthy cooling hulls down on a stale attack order. The profile
        // picker already reads units; the gate agrees with it: Zerg if
        // the lobby or the field says Zerg, Protoss only if Protoss
        // dragoons or blades stand on it.
        val foeWarriors = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
        val enemyZerg = With.enemies.exists(_.isZerg) || foeWarriors.exists(_.unitClass.isZerg)
        val enemyProtoss =
          foeWarriors.exists(u => Protoss.Dragoon(u) || Protoss.Zealot(u))
        val zergRules = enemyZerg && ! enemyProtoss
        val cooling = ! dragoon.holdsForVolley(unit.cooldownLeft)
        val coolingEarly = KiteEngine.pressesEarly(zergRules, cooling, meleeChase)
        val hydraClosing = unit.matchups.threatsInPixels(profile.chaseTiles * 32.0).exists(t =>
          t.likelyStillThere && Zerg.Hydralisk(t))
        val hydraPress = Protoss.Dragoon(unit) &&
          KiteEngine.fleesHydras(zergRules, unit.shieldPoints, unit.cooldownLeft, hydraClosing)
        Protoss.Dragoon(unit) && zergRules &&
          (KiteEngine.kitesZergDuel(unit.shieldWound, unit.matchups.threats.exists(t =>
            t.likelyStillThere && t.unitClass.melee &&
              unit.pixelDistanceEdge(t) * Maff.inv32 <= 2.0)) || coolingEarly || hydraPress)
      }
      // Press breakdown for the KiteGate tripwire (owner order,
      // ZealDrag_v_LingsHydra): when the gate stands a pressed hull
      // down, the trace must show which leg failed - race, cooling,
      // chase, wound or contact - instead of a bare pvz=false.
      // By-name, so an unarmed KiteGate never pays for it.
      def pressWhy: String = {
        val dragoon = KiteProfiles.asDragoon(profile)
        val foeWarriors = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior).toVector
        val raceZerg = With.enemies.exists(_.isZerg)
        val unitZerg = foeWarriors.exists(_.unitClass.isZerg)
        val raceProtoss = With.enemies.exists(_.isProtoss)
        val unitProtoss = foeWarriors.exists(u => Protoss.Dragoon(u) || Protoss.Zealot(u))
        val enemyZerg = raceZerg || unitZerg
        val enemyProtoss = unitProtoss
        val zergRules = enemyZerg && ! enemyProtoss
        val cooling = ! dragoon.holdsForVolley(unit.cooldownLeft)
        val melee2 = unit.matchups.threats.exists(t =>
          t.likelyStillThere && t.unitClass.melee &&
            unit.pixelDistanceEdge(t) * Maff.inv32 <= 2.0)
        val hydraClosing = unit.matchups.threatsInPixels(profile.chaseTiles * 32.0).exists(t =>
          t.likelyStillThere && Zerg.Hydralisk(t))
        s"zerg=$zergRules cool=$cooling chase=$meleeChase wound=${unit.shieldWound} melee2=$melee2 hydra=$hydraClosing hp=${unit.shieldPoints} cd=${unit.cooldownLeft} raceZ=$raceZerg unitZ=$unitZerg nFoe=${foeWarriors.size} raceP=$raceProtoss unitP=$unitProtoss"
      }
      val verdict = (combat.distances.readyToApproachTarget || noVolley || profile.exemptFromVolley( unit.totalHealth) || combat.shouldChase || loneBlade) && bladeArrival && ! outlier && ! forced && ! screened && (tradeWorth || (bypassWorth && pvzSwarm))

      (verdict, s"ready=${combat.distances.readyToApproachTarget} noVolley=$noVolley loneBlade=$loneBlade arrival=$bladeArrival outlier=$outlier forced=$forced screened=$screened worth=$tradeWorth pvz=$pvzSwarm ${pressWhy}")
    }

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      val (open, why) = outerGate(unit, combat, bypassWorth = true)
      if ( ! open) {
        Debugging.Probe.note("KiteGate", unit.id, why)
        UnitControl.Declined
      }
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

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      val (open, why) = KiteDuelStage.outerGate(unit, combat, bypassWorth = false)
      if ( ! open) {
        // Decline ledger (owner order, 5Drag_v_Lings): an abstaining duel
        // stands the hull down on a stale attack order while melee chews
        // it - name the veto so the trace shows who stood the frame down.
        // Change-only, like every other probe.
        Debugging.Probe.note("CloseGate", unit.id, why)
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

      if ( ! SuicideEngageBehavior.run(unit) && ! IdleEngageBehavior.run(unit)) CoolingSlideBehavior.run(unit, combat)
      UnitControl.Claimed
    }
  }

  val duelStages: Vector[BehaviorStage] = Vector(
    PushDuelStage,
    ScavengeDuelStage,
    FormationDuelStage,
    VolleyDuelStage,
    KiteDuelStage,
    CloseDuelStage,
    CoolingSlideDuelStage)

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
}

class CombatEngagement(combat: Combat, unit: FriendlyUnitInfo) {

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
    // forming, an ahead hull falls straight back to the line instead of
    // posing, dueling, charging or marching alone - the dress, the march
    // and every duel leg assume a formed line, so nothing outranks the
    // fallback. Gated strictly on FormationPending: once the squad
    // fights, the duel owns every frame.
    if (unit.squad.exists(squad => SquadState.update(squad, With.frame) == SquadState.FormationPending) &&
      ApproachEnemyFormation.adjustLine(unit, combat)) return true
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
    val (claimed, phase) = FightFlow.dispatch(unit, combat, techAdvance, advance)
    Debugging.Probe.note("Duel", unit.id, s"claimed=$claimed phase=${phase.map(_.key).getOrElse("-")} ready=${unit.ready} tech=${combat.technique}")
    // Tail net (verbatim terminal): whoever the phases leave behind
    // cools down through it; vs Zerg and Terran it stands down and the
    // frame falls through to whoever runs after Combat, exactly like
    // the old dispatch tail did.
    if ( ! claimed) {
      val tailClaimed = Tactic.Squads.Decisions.SquadState.allows(unit, EngagePipeline.CoolingSlideDuelStage.name) && EngagePipeline.CoolingSlideDuelStage.shouldRun(unit, combat, advance).claimed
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
      // Hits-taken ledger, same frame: every hp drop counts as a landed
      // hit, no matter the guns. The kite answers for it at game end.
      if (unit.unitClass.isWarrior) HitsTaken.bump(unit.id, unit.unitClass.toString, unit.totalHealth)
    } else {
      // Unready on entry: no bids were posted (the seam drops slept
      // frames), the resolve only clears the window for the next unit.
      CommanderCore.resolveBids(unit)
      // Tripwire for starved duels: the dispatch voted for the duel but
      // the legs never ran - a sleeping march or a legacy brain issuing
      // orders ahead of the technique does exactly this. Counted, not
      // probed: one integer per frame, read once at game end.
      DuelStarvation.bump(unit.id, unit.unitClass.toString)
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
