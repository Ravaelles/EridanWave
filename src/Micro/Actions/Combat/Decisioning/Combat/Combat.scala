package Micro.Actions.Combat.Decisioning.Combat

import Debugging.Probe
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.UnitControl
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Skirmish.{DragoonMineDefuseBehavior, HandleEnemyCombatBuildings}
import Micro.Actions.Combat.Decisioning.Combat.Dress.{AbuseBehavior, ApproachEnemyFormation}
import Micro.Actions.Combat.Decisioning.Combat.Close.DragoonCarrierBehavior
import Micro.Actions.Combat.Decisioning.Combat.Retreat.PotshotBehavior
import Micro.Actions.Combat.Decisioning.Combat.Search.{DarkTemplarHuntBehavior, HuntBehavior, SearchBehavior}
import Micro.Actions.Combat.Decisioning.Combat.Shoot.{AimBehavior, DragoonStandBehavior}
import Micro.Actions.Combat.Maneuvering.AvoidDarkTemplar
import Micro.Actions.Combat.Maneuvering.AvoidLurkers
import Micro.Actions.Combat.Maneuvering.AvoidStorm
import Micro.Actions.Combat.Maneuvering.ArtilleryKeepOff
import Micro.Actions.Combat.Tactics.Brawl
import Micro.Agency.Commander
import Micro.Agency.UnitIntentionReason
import Micro.Coordination.Pushing.TrafficPriorities
import Tactic.Squads.Decisions.ClusterPosture
import Tactic.Squads.Decisions.MotionVerdict
import Tactic.Squads.Decisions.RetreatVerdict
import Tactic.Squads.MarchOrders
import Micro.Targeting.BreakTerranWallIn
import Micro.Targeting.EnemyWallInDetected
import Micro.Targeting.FocusMemory
import Micro.Targeting.ProtossWallIn
import Micro.Targeting.ReaverTargets
import Micro.Targeting.Target
import Micro.Targeting.TargetChaff
import Micro.Targeting.WallBreachTarget
import Micro.Targeting.ZealotDragoonSupport
import Information.Battles.ArmyStrength
import Micro.Targeting.WorkerSpread
import Micro.Actions.Combat.Decisioning.Formation.FormationHold
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Group.GenericFriendlyUnitGroup
import Tactic.Squads.Group.TFriendlyUnitGroup
import Tactic.Squads.Group.UnitGroup
import Utilities.DispatchBand
import Utilities.Time.Forever
import Utilities.?
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold, CombatSituation, CombatDistances, AttackIfReadyBehavior, AlwaysAttackInRange, ContainFireBehavior}

/**
 * Technique dispatch pipeline (one explicit list, first claim wins):
 * reorder by moving a line, disable by commenting one out. Bands say
 * which arbitration each stage fights in; the sequence below is the
 * contract, pinned by TechniqueDispatchOrderSuite. Every expression
 * below is the old ladder line verbatim - the list changes the shape,
 * never the behavior.
 */
private[Decisioning] object TechniquePipeline {

  /**
   * Live storms outrank everything: a hull standing in the cell trades
   * its volley for burn ticks, so the leave claims before killers,
   * shells and duels alike. Any mobile hull; the bullet owns the cell.
   */
  object AvoidEffectsStage extends BehaviorStage("AvoidEffects", DispatchBand.High, UnitIntentionReason.Dodge) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
      unit.canMove

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(AvoidStorm.act(unit))
  }

  /**
   * Unseen killers outrank every formation and duel: a remembered Lurker
   * or cloaked Templar kills the line that rallies or engages through
   * its memory, so the dodge claims before Walk, Aim, retreat and fight.
   * Grounded warriors only: flyers pass over both killers untouched.
   */
  object AvoidStage extends BehaviorStage("Avoid", DispatchBand.High, UnitIntentionReason.Dodge) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
      ! unit.flying && unit.unitClass.isWarrior

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(AvoidDarkTemplar.act(unit) || AvoidLurkers.act(unit))
  }

  /**
   * Siege shells outrank everything below: a detected ground unit that
   * does not want the tank battle steps past the shell line before any
   * march, duel or retreat plan runs. Runs before the Fallback potshot
   * on purpose - a sleeping hull claims the potshot without firing and
   * would otherwise pose inside the shells instead of leaving them.
   * The two static keep-offs live one home below
   * (HandleEnemyCombatBuildings), the duel and the retreat below them.
   * Mobile ground hulls: the formation below walks Reavers and
   * detectors through their own disciplines.
   */
  object StaticKeepOffStage extends BehaviorStage("StaticKeepOff", DispatchBand.High, UnitIntentionReason.Dodge) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
      ! unit.flying && unit.canMove && ! Protoss.Reaver(unit)

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(HandleEnemyCombatBuildings.run(unit, combat, advance))
  }

  /** The technique executes inside the fight its band allows. */
  object WalkStage extends BehaviorStage("Walk", DispatchBand.Medium, UnitIntentionReason.March) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    /**
     * Mop-up ownership of unclaimed frames (pure flags for the suite):
     * the dress and the retreat keep frames where contact or a fresh
     * trail exists to form against, so the march never steals a
     * forming line or a withdrawal - with nothing left to dress for
     * the mop-up roams instead of milling at the terminus until the
     * clock runs out (3Drag_v_Zealots closure).
     */
    def mopUpOwnsUnclaimed(
      dressHeld: Boolean,
      retreatHeld: Boolean,
      hasVisibleEnemies: Boolean,
      freshExists: Boolean): Boolean =
      ! retreatHeld && (! dressHeld || (! hasVisibleEnemies && ! freshExists))

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
      // A latched mop-up owns the march gait: while the committed memory
      // stays huntable the line walks it down instead of marching home
      // and back every few frames (endgame Walk<->Hunt timeouts). The
      // Search phase can be skipped by the order hint on targetless
      // frames, so the stage claims the latch itself instead of standing
      // down for a Hunt that never runs (1DragWounded f176-189: 13 blind
      // frames milling while the volley window rotted).
      if (HuntBehavior.huntLatched(unit)) return UnitControl.claimedIf(HuntBehavior.run(unit))

      if (combat.technique == Walk) {
        // Fresh trails hunt first (owner order, 1DragWounded): blind with
        // a fresh memory the hull walks the trail down instead of roaming
        // ghosts - the duel declined and the hint skipped the Search
        // phase, so WalkStage owns the first latch. Stale trails and roam
        // fall through to the search below. The roam latch rides through
        // distant sighting blips (one holder with the Hunt roam above),
        // local contact releases it.
        val roamHeld = HuntBehavior.roamHeld(unit)
        val hunted = HuntBehavior.run(unit, roamHeld)
        val searched = ! hunted && SearchBehavior.run(unit, roamHeld)

        return UnitControl.claimedIf(if (hunted || searched) true else combat.maneuvers.walk())
      }

      // Mop-up owns unclaimed frames (owner order, Drag_v_LingsUpg): reaching
      // this stage means the duel declined, whatever the technique. Fresh
      // trails hunt first - blind with a fresh memory the hull walks the
      // trail down instead of roaming ghosts; stale trails roam through
      // the search below. The dress and the retreat keep frames where
      // contact or a fresh trail exists to form against - with nothing
      // left to dress for the mop-up roams instead of milling.
      val dressHeld =
        Tactic.Squads.Decisions.MotionVerdict.held(unit.id, With.frame) == Tactic.Squads.Decisions.MotionVerdict.Dress
      val retreatHeld = Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame)
      val hasVisibleEnemies = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior)
      val freshExists = HuntBehavior.huntables(unit).exists(t =>
        HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding))
      if ( ! mopUpOwnsUnclaimed(dressHeld, retreatHeld, hasVisibleEnemies, freshExists)) return UnitControl.Declined
      // One roam vintage for both legs below (owner order, unit-state
      // follow-up N1): the hunt and the search roam the same spot
      // through the same flicker instead of trading destinations.
      val roamHeld = HuntBehavior.roamHeld(unit)
      if (HuntBehavior.run(unit, roamHeld)) return UnitControl.Claimed

      return UnitControl.claimedIf(SearchBehavior.run(unit, roamHeld))

      UnitControl.Declined
    }
  }

  object AimStage extends BehaviorStage("Aim", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = ! unit.canMove

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(combat.technique == Aim && AimBehavior.run(unit, combat))
  }

  object DodgeStage extends BehaviorStage("Dodge", DispatchBand.Medium, UnitIntentionReason.Dodge) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove && ! unit.loaded

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(combat.technique == Dodge && combat.maneuvers.dodge())
  }

  /** Retreat potshot: Fallback shoots while leaving. */
  object PotshotStage extends BehaviorStage("Potshot", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    // Any hull the Fallback picks: the pick below owns the gun check,
    // and the stage claims the cadence even with no shot to fire.
    // A held retreat shoots through every leaving technique, not just
    // Fallback: an Abuse dragoon walking home carries its gun in silence
    // otherwise (ZealDrag mirror: hundreds of loaded frames, no shot).
    // The verdict owns the retreat, never the technique - a unit that
    // is not leaving keeps its duel below.
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(leavesWithGun(combat) && PotshotBehavior.run(unit, combat))

    private def leavesWithGun(combat: Combat): Boolean =
      combat.technique == Fallback ||
        (RetreatVerdict.heldArmy(With.frame) &&
          (combat.technique == Fight || combat.technique == Abuse))
  }

  /**
   * Always-attack victims outrank retreat: grounded anti-air shoots
   * Scourge, Carriers and the rest on sight - even while retreating.
   * A shot in range never waits for the duel to start or the retreat
   * to finish; the ladder picks, the gun fires, the frame ends here.
   * Grounded warriors: the sky and the helpless never reach for a gun.
   */
  object AlwaysAttackStage extends BehaviorStage("AlwaysAttack", DispatchBand.High, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
      ! unit.flying && unit.unitClass.isWarrior

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(AlwaysAttackInRange.run(unit, combat.shouldRetreat, advance))
  }

  /**
   * Main-base Templar hunt: a detected enemy DT inside forty ground
   * tiles of our main must die, even out of contact - the army walks
   * it down instead of scoring shinier fights. Already dueling one
   * in range keeps its duel; Reavers and our own Templars keep
   * their own disciplines.
   */
  object DarkTemplarHuntStage extends BehaviorStage("DarkTemplarHunt", DispatchBand.High, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
      ! unit.flying && unit.unitClass.isWarrior && unit.unitClass.attacksGround &&
        ! Protoss.Reaver(unit) && ! Protoss.DarkTemplar(unit)

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(DarkTemplarHuntBehavior.run(unit))
  }

  /**
   * A fresh hot Dragoon shoots the Terran in range instead of running
   * from it - but never under siege, the line above already claimed it.
   */
  object DragoonStandStage extends BehaviorStage("DragoonStand", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit)

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(advance && DragoonStandBehavior.run(unit, combat))
  }

  /**
   * A shielded Dragoon answers a Carrier in range and closes a pathed
   * one inside eleven tiles instead of retreating past the kill.
   */
  object DragoonCarrierStage extends BehaviorStage("DragoonCarrier", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit)

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(advance && DragoonCarrierBehavior.run(unit, combat))
  }

  /**
   * A Dragoon that spots a detected Spider Mine inside ten tiles
   * shoots it instead of walking into it - but only with no enemy
   * that can answer inside twelve; under guns the duel owns the
   * frame. Advancing only: a retreating hull keeps running.
   */
  object DragoonMineDefuseStage extends BehaviorStage("DragoonMineDefuse", DispatchBand.Medium, UnitIntentionReason.Dodge) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit)

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(advance && DragoonMineDefuseBehavior.run(unit))
  }

  /**
   * A covering rearguard shoots victims of opportunity and holds the
   * line while the cluster withdraws instead of turning with it. With
   * nothing to shoot it falls through and retreats with everyone.
   * Any hull the squad covers: the squad owns who holds the line.
   */
  object RearguardStage extends BehaviorStage("Rearguard", DispatchBand.Medium, UnitIntentionReason.Formation) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(unit.squad.exists(_.coversRetreat(unit.id)) && (AlwaysAttackInRange.run(unit, willRetreat = true, advance = false) || ContainFireBehavior.run(unit)))
  }

  /** Retreat owns survival: the walk to safety ends the frame. */
  object RetreatStage extends BehaviorStage("Retreat", DispatchBand.High, UnitIntentionReason.Survival) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(combat.shouldRetreat && Micro.Actions.Combat.Maneuvering.Retreat(unit))
  }

  /**
   * Brawl claims only allowed brawls: melee hulls that can move trade
   * blows instead of glitching on re-targets. Ranged hulls never
   * reach for it; the duel below owns their fight.
   */
  object BrawlStage extends BehaviorStage("Brawl", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
      unit.canMove && (unit.is(Zerg.Zergling) || unit.unitClass.melee)

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      // An outlier never brawls alone (owner order): far ahead fighting
      // while the pack's heart is clean it rejoins the centroid through
      // the terminal below - trading solo donates the hull either way.
      // Arrival hands back with the rally legs (same vote, same band):
      // an arrived hull brawls with its pack instead of standing down.
      UnitControl.claimedIf(combat.shouldEngage && advance &&
        ! (Tactic.Squads.MarchOrders.outlierStandsDown(unit) &&
          unit.pixelDistanceCenter(unit.squad.map(_.centroidGround).getOrElse(unit.pixel)) > 3 * 32) &&
        Brawl.allowed(unit) && Brawl(unit))
  }

  /**
   * Abuse owns range: kits that outrange the duel poke instead of
   * trading volleys. Only hulls the doctrine covers - the ladder
   * whitelists abusers, everyone else fights fair.
   */
  object AbuseStage extends BehaviorStage("Abuse", DispatchBand.Medium, UnitIntentionReason.Duel) {
    override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
    def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.unitClass.abuseAllowed

    def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
    def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
    def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

    protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
      UnitControl.claimedIf(combat.technique == Abuse && advance && {
        // Winners plant (owner order): a duel billed three-to-two with
        // the longer gun and no blades on top shoots from the line
        // instead of poking - the poke's in-out cadence dithers against
        // fast closers and the won trade dies loading. Cooling hulls
        // keep the poke (the kite owns cooling feet); loaded hittable
        // guns plant through the shared volley verdict below.
        val plants = combat.target.exists(t => ApproachEnemyFormation.winsStanding(unit, t)) &&
          VolleyHold.shouldVolley(
            retreating = combat.shouldRetreat,
            cooldownLeft = unit.cooldownLeft,
            hasHittable = unit.matchups.targetsInRange.nonEmpty)
        if (plants) {
          if (AttackIfReadyBehavior.run(unit, combat)) true
          else { Commander.hold(unit); true }
        } else AbuseBehavior.run(unit, combat)
      })
  }
}

final class Combat(unit: FriendlyUnitInfo) extends Action with CombatSituation {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Context holder, not a behavior: every agent owns one, the combat
  // pipeline reads through it. The contract still applies (no skips),
  // so kinds/races/entry read universally true.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = true
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  var restrained            : Boolean = false
  var restrainedFrames      : Double  = 0.0
  /** Slowlot safety margin, written once per frame by FightSnapshot.read
    * (owner order, rule 11): yield while the nearest slow blade's margin
    * falls under the HP-scaled required - every shooting leg reads this
    * vintage instead of recomputing the edge. */
  var marginHold            : Boolean = false
  /** Slowlot crowd hold, written once per frame by FightSnapshot.read
    * (owner order, Drag_v_Zeal, rule 11): more than three slow blades
    * inside three tiles keep the hull yielding until at most two stay
    * inside three-two - every shooting leg reads this vintage through
    * VolleyHold.isAllowedToVolley beside the margin above. */
  var crowdedHold           : Boolean = false
  /** Forced-duel window, written once per frame by FightSnapshot.read
    * (owner order, rule 11): a healthy warrior with a hittable victim
    * inside the forced band owns a fight approach - the state reads it
    * to close instead of dressing, the fight leg and the march brace
    * below read this vintage instead of rescanning the victim. */
  var forcedDuel            : Boolean = false
  var forcedVictim          : Option[UnitInfo] = None
  /** Live contact band, written once per frame by FightSnapshot.read
    * (owner order, rule 11): a live visible warrior inside our reach
    * plus two - the march legs and the fight forced attack below read
    * this vintage instead of rescanning the enemy set each. */
  var foeNearContact        : Boolean = false
  var technique             : Technique = Fight
  var framesUntilShot       : Int = Forever()
  var framesToPokeTarget    : Option[Int] = None
  var idealTargetDistance   : Double = _
  var hasSpacetimeToPoke    : Boolean = _
  var breakFormationToAttack: Boolean = _
  var trapped               : Boolean = _

  private[Decisioning] val techniques  = new CombatTechniques(this, unit)
  private[Decisioning] val distances   = new CombatDistances(this, unit)
  private[Decisioning] val maneuvers   = new CombatManeuvers(this, unit)
  private[Decisioning] val engagement  = new CombatEngagement(this, unit)

  private[Decisioning] def group                 : UnitGroup with TFriendlyUnitGroup = unit.squad.orElse(unit.friendlyTeam).getOrElse(new GenericFriendlyUnitGroup(unit))
  private[Decisioning] def target                : Option[UnitInfo]  = unit.agent.toAttack
  private[Decisioning] def squadEngagedUpon      : Boolean = unit.squad.map(_.engagedUpon).getOrElse(unit.matchups.engagedUpon)
  private[Decisioning] def squadEngagingOn       : Boolean = unit.squad.map(_.engagingOn).getOrElse(unit.matchups.engagingOn)
  private[Decisioning] def fightConsensus        : Boolean = unit.squad.map(_.fightConsensus).getOrElse(unit.agent.shouldFight)
  private[Decisioning] def targetFleeing         : Boolean = target.exists(t => t.canMove && Maff.isTowards(unit.pixel, t.pixel, t.angleRadians))

  /**
   * Designated victim truly in range (owner order, Dragoons_v_Zealots
   * stuck-211f): the volley gate and the march gate read one vintage -
   * a grid-hittable blip past the geometric epsilon must never hold
   * the march while the volley it protects cannot fire. Inside the
   * epsilon the shot is real; on the line the hull closes instead.
   */
  private[Decisioning] def designatedInRange: Boolean = target.exists(t =>
    unit.inRangeToAttack(t) && VolleyHold.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))
  private[Decisioning] def targetDistanceHere    : Double  = target.map(unit.pixelDistanceEdge).getOrElse(0d)
  private[Decisioning] def targetDistanceThere   : Double  = target.map(unit.pixelDistanceEdgeFrom(_, unit.agent.destinationNext())).getOrElse(0d)
  private[Decisioning] def formationHelpsEngage  : Boolean = targetDistanceThere <= Math.min(targetDistanceHere, target.map(unit.pixelRangeAgainst).getOrElse(0d))
  private[Decisioning] def formationHelpsChase   : Boolean = targetDistanceThere <= targetDistanceHere
  // How much of the engage formation sits in its slots (1.0 = the line is formed).
  // Supplies FormationHold.shouldAdvanceInFormation; empty/missing formation counts as formed so it never blocks.
  private[Decisioning] def formationReadiness    : Double  = unit.formationEngage
    .map(f => FormationHold.fractionInSlot(f.placements.view.map(p => p._1.pixelDistanceCenter(p._2))))
    .getOrElse(1.0)
  private[Decisioning] def idealDistanceForward  : Double  = target.map(unit.pixelDistanceEdge(_) - idealTargetDistance).getOrElse(0d)
  private[Decisioning] def confidentEnoughToChase: Boolean = unit.confidence11 > confidenceChaseThreshold
  private[Decisioning] val confidenceChaseThreshold = 0.25
  private[Decisioning] def shouldChase           : Boolean = (idealDistanceForward > 0 && confidentEnoughToChase && targetFleeing) || (target.exists(_.isAny(Terran.SiegeTankSieged, Protoss.Reaver) && ! With.fingerprints.bio()) && ! unit.flying && ! Protoss.Reaver(unit))
  private[Decisioning] def allThreatsAbusable    : Boolean = unit.matchups.threats.forall(t => canAbuse(t) || t.pixelsToGetInRange(unit) > 24 * 5)
  private[Decisioning] def nudged                : Boolean = unit.agent.receivedPushPriority() > TrafficPriorities.Nudge
  private[Decisioning] def nudgedTowards         : Boolean = nudged && Maff.isTowards(unit.pixel, unit.agent.destinationNext(), unit.agent.receivedPushForce().radians)
  private[Decisioning] def pushThrough           : Boolean = shouldEngage && unit.formationEngage.isDefined && nudged && nudgedTowards && ! unit.flying
  private[Decisioning] def ground10              : Double  = ?(unit.flying, 0, 1)
  private[Decisioning] def shouldRetreat         : Boolean = techniqueIs(Fallback, Flee, Excuse)
  private[Decisioning] def shouldEngage          : Boolean = techniqueIs(Fight, Abuse, Scavenge)
  private[Decisioning] def canAbuse(t: UnitInfo) : Boolean = unit.canAttack(t) && unit.squadIntent.canFight && ( ! t.canAttack(unit) || (unit.topSpeed > t.topSpeed && unit.pixelRangeAgainst(t) > t.pixelRangeAgainst(unit)))

  override def allowed(unit: FriendlyUnitInfo): Boolean = (unit.canMove || unit.canAttack) && unit.squadIntent.canFight
  override def perform(unused: FriendlyUnitInfo = null): UnitControl = {
    restrained = false
    innerPerform()
    restrainedFrames += ?(restrained, 1.0, -0.5) * With.framesSince(unit.agent.lastFrame)
    restrainedFrames = Math.max(0, restrainedFrames)
    UnitControl.claimedIf(! unit.ready)
  }
  def innerPerform(): Unit = {
    acquireTarget()
    updateVerdicts()
    selectTechnique()
    dispatchByTechnique()
    // Final target log (owner order): whoever named the victim signed it,
    // so the line shows frame, hull, victim with hp/shields and the
    // choosing class - the split has nowhere to hide. Change-only by
    // Probe construction: a repeated pick stays silent.
    unit.agent.toAttack match {
      case Some(t) =>
        val side = if (t.isEnemy) "Enemy" else if (t.isFriendly) "Our" else "Neutral"
        Probe.note("Target", unit.id,
          s"-> ${t.unitClass}#${t.id} ($side, ${t.hitPoints}hp ${t.shieldPoints}sh) src=${unit.agent.toAttackSource} sq=${unit.squad.map(_.hashCode).getOrElse(0)}")
      case None =>
        Probe.note("Target", unit.id, "-")
    }
  }

  // A corpse is not a target: the ladder only fills an empty slot, so a
  // stale kill (squad focus included) would pin the unit on thin air
  // forever while real buildings stand next door. Remembered fogged
  // contacts keep alive=true, so only confirmed kills release the slot.
  // Lifted off counts as gone for whoever cannot hit air - a tasked
  // building that takes to the sky is re-picked, not chewed through. A
  // memory is not a contact either: with another hittable target in
  // range the fogged recollection drops and the ladder re-picks, so a
  // zealot posed at a far memory shoots the base a tile away instead.
  // The pack's committed head is exempt: the pack chose that victim
  // deliberately through the shared queue, so dropping it here just
  // re-picks the same head next frame - or worse, flaps to a solo duel
  // while the pack keeps chewing.
  private def releaseStaleTarget(): Unit =
    if (unit.agent.toAttack.exists(t =>
      ! t.alive
      || TargetChaff.isChaff(t.unitClass)
      || Target.shouldDropLifted(t.unitClass.isFlyingBuilding, unit.canAttackAir)
      || (Target.shouldDropMemory(
        targetVisible = t.visible,
        otherHittableInRange = unit.matchups.targetsInRange.exists(o =>
          o.visible && o.id != t.id && unit.canAttack(o))) &&
        ! unit.squad.exists(s => FocusMemory.read(s).headOption.contains(t.id))))) unit.agent.toAttack = None

  /**
   * Worker spread (unit-owned claim): when the ladder picked a worker and
   * more are hittable, deal by attacker id instead of queuing the whole
   * line on the weakest one. Only re-points worker picks - combat targets
   * keep the ladder's word untouched, and a lone worker keeps its duel.
   */
  private def spreadWorkers(): Unit = {
    if ( ! unit.agent.toAttack.exists(_.unitClass.isWorker)) return

    val hittable = unit.matchups.targetsInRange.filter(_.unitClass.isWorker).sortBy(_.id).toVector
    if (hittable.size < 2) return

    val pick = hittable(WorkerSpread.pickSlot(unit.id, hittable.size))
    if ( ! unit.agent.toAttack.contains(pick)) {
      unit.agent.act("SpreadWorkers")
      unit.agent.toAttack = Some(pick)
      unit.agent.toAttackSource = "spread-workers"
    }
  }

  private def acquireTarget(): Unit = {
    releaseStaleTarget()
    // Reaver special picks first: vs Zerg the nearest detected Lurker
    // outranks masonry, vs Protoss the nearest Dark Templar does.
    // Loaded and unarmed hulls keep the old targeting untouched.
    if (unit.agent.toAttack.forall(t =>
      ! Zerg.Lurker(t) && ! Protoss.DarkTemplar(t))) ReaverTargets.check(unit)
    // Zealot support (pre-Target doctrine, rule 19): a blade inside five
    // tiles of a gun takes the gun's fight instead of its own nearest -
    // support first, exposure never. Ground enemies only.
    if (unit.agent.toAttack.isEmpty) ZealotDragoonSupport.check(unit)
    if (unit.agent.toAttack.isEmpty) {
      Target.choose(unit)
    }
    // Single ownership (owner order): in a pack fight the squad victim
    // is authoritative every frame - a slot pinned on an approach-time
    // ladder pick splits fire for the whole duel, because the ladder
    // only runs on an empty slot. Outside pack fights the slot keeps
    // its pick: no flap, finish what you started. Ranged hulls only;
    // the brawl owns the blades.
    if (unit.agent.toAttack.nonEmpty &&
      unit.unitClass.canAttack && ! unit.unitClass.melee &&
      unit.squad.exists(FocusMemory.packFighting)) {
      Target.choose(unit)
    }

    WallBreachTarget.run(unit)
    // Detected wall-in fight first: blades and fresh guns chew the depot
    // nearest the cluster instead of posing before it - spent hulls
    // yield the frame to the retreat instead.
    // A Protoss wall gets the same treatment one step down: dragoons
    // chew the building nearest the cluster, wounded hulls hold off.
    // The old breach logic below stays as the fallback for everything
    // neither doctrine claims.
    if ( ! EnemyWallInDetected.check(unit) && ! ProtossWallIn.check(unit)) BreakTerranWallIn.run(unit)
    spreadWorkers()
    unit.agent.choosePerch()
    Commander.defaultEscalation(unit)
  }

  private def updateVerdicts(): Unit = {
    framesUntilShot       = Maff.min((Seq(unit.pixel) ++ unit.agent.perch.pixel).view.flatMap(p =>  unit.matchups.threats.map(_.framesToGetInRange(unit, p)))).getOrElse(Forever())
    framesToPokeTarget    = target.map(unit.framesToLaunchAttack(_) + unit.unitClass.framesToPotshot + With.reaction.agencyMax + With.latency.latencyFrames)
    idealTargetDistance   = distances.getIdealTargetDistance
    hasSpacetimeToPoke    = framesToPokeTarget.exists(_ < framesUntilShot) && unit.agent.perch.pixel.forall(p => ! unit.matchups.threats.exists(t => t.inRangeToAttack(unit, p.project(t.pixel, 16))))
  }

  private def selectTechnique(): Unit = {
    techniques.selectBaseTechnique(safePassage)
    techniques.applyTransitions()
    techniques.syncConsensus()
    Debugging.Probe.note("Tech", unit.id, technique.toString)
  }

  private def safePassage: Boolean =
    unit.matchups.ignorant || unit.topSpeedTransported >= 0.9 * group.meanTopSpeed && unit.matchups.pixelsToThreatRange.forall(_ > 32 * ?(unit.agent.receivedPushPriority() < TrafficPriorities.Bump, 2, 16))

  /**
   * Dispatch order is load-bearing (first claim wins - never reorder
   * without reading every leg below). Bands, top to bottom: HIGH owns
   * survival and unconditional kills (unseen killers, shells, the
   * always-attack ladder, static keep-off); MEDIUM owns the duel
   * (stands, chases, brawls, engages, and the rearguard cover that
   * holds instead of turning); LOW is whatever the squad phase decided
   * before us (march legs, slots, rally). A higher band with a live
   * claim ends the dispatch - lower bands are not even asked, so no
   * threshold inside them can overrule a retreat, a dodge or a snipe.
   */
  private def dispatchByTechnique(): Unit = {

    // The cluster posture bounds the duel claims: Withdraw/Regroup never
    // brawl, abuse, stand or chase - the technique only picks how inside
    // Fight/HoldLine. Squads without a posture keep the full dispatch.
    // The held verdict bounds the duel from below too: posture opens it,
    // the verdict closes it. While held, the advance-gated lines (stands,
    // brawls, abuses, kites, the engage below) do not run and the unit
    // coasts on the march home order, shooting only through the
    // always-attack ladder and the retreat potshot above.
    val posture = unit.squad.flatMap(_.battlePosture)
    val overruled = ClusterPosture.overrulesRetreat(
      posture,
      Information.Battles.ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits))
    // Committed UMS duelists advance while no retreat is held: the sim
    // forecasts trades, but a losing trade the unit can kite is still a
    // duel, and without advance the technique never runs - the march
    // walks losing duels out of the map instead of kiting them. Same
    // held verdict the march obeys, so both phases agree.
    val umsDuelistAdvances = With.umsMode && unit.agent.commit &&
      ! (RetreatVerdict.heldArmy(With.frame) && ! overruled)
    // The dressed line owns the approach: while the far-wait holds, the
    // duel waits with the march instead of charging through it - first
    // volley plus concave beats a meeting engagement. Releases on
    // contact (the wait itself releases), so the duel loses nothing.
    // Ghost hunts and victim shots do not need advance and keep running.
    // The held Dress covers the pack dress too: a unit the march holds
    // for its pack does not duel past the line through its own orders.
    // The hold lags the release by the bus window; contact answers on
    // the next ticks, never on the old line.
    val advance = ((posture.forall(ClusterPosture.advances) && (! RetreatVerdict.heldArmy(With.frame) || overruled)) ||
      umsDuelistAdvances) && ! MarchOrders.farWaitHolding(unit) &&
      ! MarchOrders.assemblyHolding(unit) &&
      MotionVerdict.held(unit.id, With.frame) != MotionVerdict.Dress

    // FightFlow owns the whole duel dispatch (owner order): one ordered
    // table of phases instead of the technique-plus-engage loops - the
    // stages keep their exact gates, only the global order is new.
    // engage() runs unconditionally here (it used to need an unclaimed
    // technique plus fight-and-advance); retreat, walk and dodge frames
    // claim through their own phases now instead of skipping the duel.
    // The bid window opens and resolves once inside the dispatch.
    engagement.engage(advance)
  }

  private[Decisioning] def techniqueIs(candidates: Technique*): Boolean = candidates.contains(technique)
  private[Decisioning] def transition(newTechnique: Technique, predicate: => Boolean): Unit = {
    if (unit.ready && technique.canTransition(newTechnique) && predicate) {
      technique = newTechnique
      // Retreats carry their reason plus both skim shares in parens -
      // a stronger army routing with no enemy in front reads exactly
      // what it voted and at what odds, instead of a bare Retreat.
      unit.agent.act(?(techniqueIs(Fallback, Flee, Excuse),
        Tactic.Squads.Decisions.RetreatVerdict.retreatLabel(
          unit.agent.fightReason,
          With.battles.globalAttack.us.skimStrengthUnits,
          With.battles.globalAttack.enemy.skimStrengthUnits),
        technique.toString))
    }
  }

  def tryDodge(): Boolean = maneuvers.tryDodge()
}
