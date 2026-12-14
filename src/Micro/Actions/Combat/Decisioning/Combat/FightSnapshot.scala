package Micro.Actions.Combat.Decisioning.Combat

import Lifecycle.With
import Debugging.Probe
import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold}
import Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior
import Micro.Actions.Combat.Decisioning.Combat.Search.SearchBehavior
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ApproachEnemyFormation, DressSnapshot}
import Micro.Actions.Combat.Decisioning.Combat.Technique.WalkStage
import Micro.Actions.Combat.Decisioning.Combat.Engage.CloseDuelStage
import Micro.Actions.Combat.Decisioning.Formation.FormationHold
import Micro.Actions.Combat.Decisioning.Kiting.{DuelScope, KiteDecision, KiteProfiles, KiteSituation, KiteVolley, KiteWounds, StandDown}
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
  searchWanted: Boolean,
  forcedDuel: Boolean,
  drillStandsDown: Boolean)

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
      unit.inRangeToAttack(t) && VolleyHold.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))
    val motionHeld = Tactic.Squads.Decisions.MotionVerdict.held(unit.id, With.frame)
    val target = unit.agent.toAttack
    // One vintage for the shot and the kite below: the one-touch veto
    // and the kite verdict read the same sight, never two.
    val sight = KiteSituation.read(unit, combat, dragoon)
    val scope = DuelScope.read(sight.raceZerg, sight.raceTerran, sight.foeZergUnits, sight.foeProtossDuelists)
    combat.marginHold = sight.marginHold
    combat.crowdedHold = sight.crowdedHold
    // Forced-duel window (owner order, rule 11): one vintage for the
    // state, the fight leg and the march brace below - a healthy
    // warrior with a hittable victim inside the forced band, outside
    // the contact the duel already owns. Written onto combat like the
    // margin above; the state reads the snapshot field.
    val foeNearContact = unit.matchups.enemies.exists(e =>
      e.alive && e.visible && e.unitClass.isWarrior && unit.canAttack(e, EngageAdvance.contactDuelTiles))
    combat.foeNearContact = foeNearContact
    val forcedVictim = Maff.minBy(unit.matchups.targets.view.filter(t =>
      t.alive && t.visible && t.unitClass.isWarrior && unit.canAttack(t)))(
      unit.pixelDistanceEdge(_))
    val forcedOneTouch = forcedVictim.exists(v =>
      ! KiteVolley.finisherKills(v.totalHealth, unit.damageOnNextHitAgainst(v)) &&
      KiteWounds.kitesOneTouch(scope.zergRules || scope.pvpRules, unit.totalHealth, unit.cooldownLeft, sight.nearestMeleeTiles))
    combat.forcedVictim = forcedVictim
    combat.forcedDuel = EngageAdvance.forcesDuelWindow(
      isWarrior = unit.unitClass.isWarrior,
      retreating = combat.shouldRetreat,
      oneTouchVeto = forcedOneTouch,
      tilesBeyondRange = forcedVictim.map(v => unit.pixelsToGetInRange(v) * Maff.inv32).getOrElse(Double.PositiveInfinity),
      totalHealth = unit.totalHealth,
      contactDuel = EngageAdvance.duelOwnsContact(foeNearContact),
      closeVetoed = ! Tactic.Squads.Decisions.SquadState.allows(unit, CloseDuelStage.name))
    // Margin-blocked volley (owner order, unit-state follow-up N4): a
    // loaded designated volley dies to the slowlot margin - the kite
    // below owns the frame instead of spending it. Change-only, so the
    // log counts blocked episodes, never frames.
    if (unit.cooldownLeft <= 0 && designatedInRange && ! combat.shouldRetreat && combat.marginHold)
      Probe.note("Volley", unit.id, "marginBlocksLoaded")
    // Same blocked-volley census for the other two vetoes (owner order,
    // volley audit): the mirror never fires them (no slow blades), so a
    // mixed game must name its own blocker - one probe per veto, all
    // three beside the margin above, change-only like it.
    if (unit.cooldownLeft <= 0 && designatedInRange && ! combat.shouldRetreat && combat.crowdedHold)
      Probe.note("Volley", unit.id, "crowdedBlocksLoaded")
    if (unit.cooldownLeft <= 0 && designatedInRange && ! combat.shouldRetreat &&
      KiteWounds.kitesOneTouch(scope.zergRules || scope.pvpRules, unit.totalHealth, unit.cooldownLeft, sight.nearestMeleeTiles))
      Probe.note("Volley", unit.id, "oneTouchBlocksLoaded")
    // Retreat never marches (owner order, 10Zeal_v_Lings): a held
    // army retreat routes the Retreat family, never the March one -
    // the march owns withdrawing feet only through its own verdict,
    // never through the mop-up's yield. Without this a held (even
    // overruled) retreat parks the state in Advancing while the duel
    // stays locked: pred=Kite every frame, terminal-declined, Attack
    // acts, hulls standing in the grind. Retreat outranks kite,
    // kite outranks march - the kernels enforce it structurally once
    // the march stops claiming retreat frames.
    val retreatHeldArmy = Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame)
    FightSnapshot(
      canAct = unit.alive,
      dodgeNeeded = combat.techniqueIs(Techniques.Dodge),
      // March owns the feet exactly when the WalkStage mop-up yields
      // them: the dress keeps forming frames and the roam keeps the
      // rest - but never a held retreat, which the Retreat family
      // owns outright, and never an unmoved hull, which the stuck
      // rule hands to the sweep. One kernel, two readers - the hint
      // and the stage never disagree about who walks.
      marchOwnsFeet = ! WalkStage.mopUpOwnsUnclaimed(
        dressHeld = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Dress,
        retreatHeld = retreatHeldArmy,
        hasVisibleEnemies = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
        freshExists = HuntBehavior.huntables(unit).exists(t =>
          HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding))) &&
        ! SearchBehavior.stuckMopUp(
          With.umsMode,
          unit.lastChangedPosition,
          retreatHeldArmy,
          Maff.minBy(With.units.enemy.view.filter(e => e.alive && ! e.busted))(unit.pixelDistanceEdge(_))
            .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity),
          HuntBehavior.huntables(unit).exists(t =>
            HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding)),
          unit.agent.toAttack.exists(_.visible)) && ! retreatHeldArmy,
      crucialVictimArmed = false,
      retreatOrdered = readRetreat(unit),
      loadedShot = VolleyHold.isAllowedToVolley(
        retreating = combat.shouldRetreat,
        cooldownLeft = unit.cooldownLeft,
        designatedInRange = designatedInRange,
        oneTouchVeto = KiteWounds.kitesOneTouch(
          scope.zergRules || scope.pvpRules, unit.totalHealth, unit.cooldownLeft, sight.nearestMeleeTiles),
        marginHold = sight.marginHold,
        crowdedHold = sight.crowdedHold),
      kiteWanted = KiteDecision.decide(
        dragoon,
        KiteProfiles.asZealot(profile),
        sight) != StandDown,
      dressHolds = motionHeld == Tactic.Squads.Decisions.MotionVerdict.Dress,
      closeCalled = readClose(unit),
      searchWanted = readSearch(unit, combat, target, motionHeld),
      forcedDuel = combat.forcedDuel,
      // Forced drill (owner order): while the forming window runs the
      // kite stands down for the line - the verdict below would decline
      // it through the duel permission, so the state never claims
      // Kiting here. The window above still closes, the dress still
      // forms: the old fallback order, named up front.
      drillStandsDown = unit.squad.exists(squad =>
        Tactic.Squads.Decisions.SquadState.formForced(squad, With.frame) &&
        unit.totalHealth >= KiteProfiles.DragoonVsDragoons.contactHp))
  }

  /** Retreat read: the held squad verdict, overruled by the cluster posture.
    * Corsairs never read it (owner order, Steamhammer flap): only their
    * own flee owns their feet, never the army verdict. Pressed dragoons
    * never read it either (owner order, DragZeal, unified 2026-12-14):
    * a hull pressed by slowlots duels instead of marching home with the
    * army - the same NoRetreat kernel the march arm reads, so one verdict
    * owns the frame instead of the label saying retreat while the gun
    * attacks (BetaStar f18719). */
  private def readRetreat(unit: FriendlyUnitInfo): Boolean =
    ! ProxyBwapi.Races.Protoss.Corsair(unit) &&
      ! Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.dragoonPressesSlowlot(unit) &&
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
    ! DressSnapshot.eligible(unit, combat) &&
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
