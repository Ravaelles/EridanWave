package Micro.Actions.Combat.Decisioning.Combat.Technique

import Lifecycle.With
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
