package Micro.Actions.Combat.Decisioning.Combat

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyDiscipline}
import Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior
import Micro.Actions.Combat.Decisioning.Combat.Dress.ApproachEnemyFormation
import Micro.Actions.Combat.Decisioning.Formation.FormationHold
import Micro.Actions.Combat.Decisioning.Kiting.{DuelScope, KiteDecision, KiteEngine, KiteProfiles, KiteSituation, StandDown}
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._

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

object FightSnapshot {

  /**
   * Production seam: builds the snapshot field by field from today's
   * gates. Retreat reads the held verdict like the suite pins;
   * loadedShot repeats the Volley gate verbatim; kiteWanted reads the
   * shipped kite verdict (single holder - the engine formula stays the
   * StarEngine/spec approximation); dress reads the latched feet-owner;
   * the hunt reuses its read-only latch; dodge and march-feet read the
   * technique itself, decided just before. Crucial victims stay false:
   * their pick executes shots, so the seam cannot read it without
   * splitting the kernel - the shadow measures that gap, the split is
   * queued.
   */
  def read(unit: FriendlyUnitInfo, combat: Combat): FightSnapshot = {
    val profile = KiteProfiles.forUnit(unit)
    val dragoon = KiteProfiles.asDragoon(profile)
    val designatedInRange = combat.target.exists(t =>
      unit.inRangeToAttack(t) && VolleyDiscipline.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))
    val motionHeld = Tactic.Squads.Decisions.MotionVerdict.held(unit.id, With.frame)
    val target = unit.agent.toAttack
    // One vintage for the shot and the kite below: the one-touch veto
    // and the kite verdict read the same sight, never two.
    val sight = KiteSituation.read(unit, combat, dragoon)
    val scope = DuelScope.read(sight.raceZerg, sight.raceTerran, sight.foeZergUnits, sight.foeProtossDuelists)
    FightSnapshot(
      canAct = unit.alive,
      dodgeNeeded = combat.techniqueIs(Techniques.Dodge),
      // March owns the feet exactly when the WalkStage mop-up yields
      // them: the dress and the retreat keep forming/withdrawing
      // frames, the mop-up roams the rest. One kernel, two readers -
      // the hint and the stage never disagree about who walks.
      marchOwnsFeet = ! TechniquePipeline.WalkStage.mopUpOwnsUnclaimed(
        dressHeld = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Dress,
        retreatHeld = Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame),
        hasVisibleEnemies = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
        freshExists = HuntBehavior.huntables(unit).exists(t =>
          HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding))),
      crucialVictimArmed = false,
      retreatOrdered = readRetreat(unit),
      loadedShot = VolleyDiscipline.shouldVolley(
        retreating = combat.shouldRetreat,
        unit.cooldownLeft,
        designatedInRange) &&
        // One-touch no-attack (owner order, watched game): below 18
        // total HP a zealot volley kills - a one-touch hull never takes
        // the Shoot phase with blades inside 2.6 tiles, the Kite phase
        // below (one-touch bar) owns the frame instead.
        ! KiteEngine.kitesOneTouch(
          scope.zergRules || scope.pvpRules, unit.totalHealth, unit.cooldownLeft, sight.nearestMeleeTiles),
      kiteWanted = KiteDecision.decide(
        dragoon,
        KiteProfiles.asZealot(profile),
        sight) != StandDown,
      dressHolds = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Dress,
      closeCalled = readClose(unit),
      searchWanted = readSearch(unit, combat, target, motionHeld))
  }

  /** Retreat read: the held squad verdict, overruled by the cluster posture. */
  private def readRetreat(unit: FriendlyUnitInfo): Boolean =
    Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame) &&
      ! Tactic.Squads.Decisions.ClusterPosture.overrulesRetreat(
        unit.squad.flatMap(_.battlePosture),
        Information.Battles.ArmyStrength.score(
          With.battles.globalAttack.us.skimStrengthUnits,
          With.battles.globalAttack.enemy.skimStrengthUnits))

  /** Close read: anything hittable past our own reach calls the duel in. */
  private def readClose(unit: FriendlyUnitInfo): Boolean = {
    val threats = unit.matchups.threats.view.filter(_.likelyStillThere)
    Maff.minBy(threats)(unit.pixelDistanceEdge)
      .exists(f => unit.pixelDistanceEdge(f) > unit.pixelRangeAgainst(f))
  }

  /** Search read: the blind mop-up gate plus its latch, read-only.
    * Mirrors HuntStage.execute (dressed-line veto, then the same latch):
    * prediction and dispatch claim the same frames. */
  private def readSearch(unit: FriendlyUnitInfo, combat: Combat, target: Option[UnitInfo], motionHeld: Tactic.Squads.Decisions.MotionVerdict.Mode): Boolean =
    ! ApproachEnemyFormation.eligible(unit, combat) &&
    HuntBehavior.shouldHunt(
      umsMode = With.umsMode,
      hasVisibleEnemies = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
      isWarrior = unit.unitClass.isWarrior,
      isReaver = Protoss.Reaver(unit),
      canMove = unit.canMove && ! unit.loaded,
      hasTarget = target.isDefined,
      targetVisible = target.forall(_.visible),
      targetBeyondPursuit = target.exists(t => unit.pixelsToGetInRange(t) > FormationHold.holdPursuitTiles * 32.0),
      targetBeyondSight = target.exists(t => ! t.visible && unit.pixelsToGetInRange(t) > unit.sightPixels + HuntBehavior.sightMarginPixels),
      verdictDuel = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Duel,
      dressHeld = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Dress) &&
      HuntBehavior.pickLatched(unit).exists(foe => ! foe.visible)
}
