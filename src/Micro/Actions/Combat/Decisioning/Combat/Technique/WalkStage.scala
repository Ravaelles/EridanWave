package Micro.Actions.Combat.Decisioning.Combat.Technique

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.Combat.Decisioning.Combat.Search.{HuntBehavior, SearchBehavior}
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Tactic.Squads.Decisions.{MotionVerdict, RetreatVerdict}
import Utilities.DispatchBand
import Utilities.?

/** The technique executes inside the fight its band allows. */
private[Decisioning] object WalkStage extends BehaviorStage("Walk", DispatchBand.Medium, UnitIntentionReason.March) {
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

    // Stuck mop-up (owner order, Drag_v_LingsUpg): an unmoved hull
    // with no contact, no fresh trail and no designated victim belongs
    // to the sweep even under a held dress - the march mill owns feet
    // that go nowhere. Computed once, read by both legs below and the
    // march-ownership kernel beside the dispatch, so the two never
    // disagree about whose feet these are.
    val dressHeldNow = Tactic.Squads.Decisions.MotionVerdict.held(unit.id, With.frame) == Tactic.Squads.Decisions.MotionVerdict.Dress
    val retreatHeldNow = Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame)
    val freshExistsNow = HuntBehavior.huntables(unit).exists(t =>
      HuntBehavior.isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding))
    val nearestEnemyNow = Maff.minBy(With.units.enemy.view.filter(e => e.alive && ! e.busted))(unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val stuckMopUp = SearchBehavior.stuckMopUp(
      unit.lastChangedPosition,
      retreatHeldNow,
      nearestEnemyNow,
      freshExistsNow,
      unit.agent.toAttack.exists(_.visible))

    if (combat.technique == Walk) {
      // Fresh trails hunt first (owner order, 1DragWounded): blind with
      // a fresh memory the hull walks the trail down instead of roaming
      // ghosts - the duel declined and the hint skipped the Search
      // phase, so WalkStage owns the first latch. Stale trails and roam
      // fall through to the search below. The roam latch rides through
      // distant sighting blips (one holder with the Hunt roam above),
      // local contact releases it.
      val roamHeld = HuntBehavior.roamHeld(unit)
      // Corsairs keep their own brain (owner order, Steamhammer
      // scout paralysis): the generic hunt/search roam must never
      // steal the feet the ace-pilot scout chain already claimed.
      val hunted = ! Protoss.Corsair(unit) && HuntBehavior.run(unit, roamHeld, stuckMopUp)
      // One owner walks out (owner order, BetaStar march-out): while the
      // posture says fight and no visible warrior stands inside fifteen
      // tiles, the roam stands down and the march gait below walks the
      // terminus instead of milling through the search - idling roam
      // while the column has a goal is the stop-start the log showed.
      // Trails still hunt first above; ladder and UMS walk out alike.
      val roamYields = combat.fightConsensus && Tactic.Squads.Decisions.MarchDress.skipsFormation(
        Maff.minBy(unit.matchups.enemies.view.filter(e =>
          e.alive && e.visible && e.unitClass.isWarrior))(
          unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity))
      val searched = ! hunted && ! roamYields && ! Protoss.Corsair(unit) && SearchBehavior.run(unit, roamHeld, stuckMopUp)

      return UnitControl.claimedIf(if (hunted || searched) true else combat.maneuvers.walk())
    }

    // Mop-up owns unclaimed frames (owner order, Drag_v_LingsUpg): reaching
    // this stage means the duel declined, whatever the technique. Fresh
    // trails hunt first - blind with a fresh memory the hull walks the
    // trail down instead of roaming ghosts; stale trails roam through
    // the search below. The dress and the retreat keep frames where
    // contact or a fresh trail exists to form against - with nothing
    // left to dress for the mop-up roams instead of milling. An
    // unmoved hull reads the stuck rule above: the dress never pins
    // feet that go nowhere.
    val hasVisibleEnemies = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior)
    // One vintage (F9): dressHeldNow/retreatHeldNow/freshExistsNow above
    // are the same reads - no second names to drift.
    if ( ! mopUpOwnsUnclaimed(dressHeldNow, retreatHeldNow, hasVisibleEnemies, freshExistsNow) && ! stuckMopUp) return UnitControl.Declined
    // One roam vintage for both legs below (owner order, unit-state
    // follow-up N1): the hunt and the search roam the same spot
    // through the same flicker instead of trading destinations.
    val roamHeld = HuntBehavior.roamHeld(unit)
    if ( ! Protoss.Corsair(unit) && HuntBehavior.run(unit, roamHeld, stuckMopUp)) return UnitControl.Claimed

    return UnitControl.claimedIf(! Protoss.Corsair(unit) && SearchBehavior.run(unit, roamHeld, stuckMopUp))
  }
}
