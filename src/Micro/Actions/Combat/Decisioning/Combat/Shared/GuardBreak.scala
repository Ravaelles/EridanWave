package Micro.Actions.Combat.Decisioning.Combat.Shared

import Micro.Actions.Combat.Decisioning.Combat.EngageAdvance
import Micro.Actions.Combat.Decisioning.Kiting.KiteEngine

/**
 * Stale-guard break (owner order, Dragoons_v_Zealots): an unclaimed
 * warrior still holding its spawn PlayerGuard order never fights, so
 * the frame ends with a stale order and no volley. Break the guard:
 * attack the nearest hittable foe instead of standing. Cover, never
 * doctrine - the duel dispatch owns every claimed frame; this only
 * fires where nothing claimed (tail net), and the GuardBreak act
 * keeps the stall counted while the deeper unclaimed-frame hole is
 * diagnosed. Never retreats, never boards, never touches workers.
 */
object GuardBreak {

  def shouldBreak(
    isWarrior: Boolean,
    loaded: Boolean,
    hasGuardOrder: Boolean,
    retreating: Boolean,
    hasHittable: Boolean): Boolean =
    isWarrior && ! loaded && hasGuardOrder && ! retreating && hasHittable

  /** Designated-victim cover (owner order, 4+3Zeal): an unclaimed hull
   * with a designated victim just out of reach attacks instead of
   * standing - the duel abstained and the march never picked it up,
   * but the pick sits inside the contact band, so the tail walks it
   * down instead of posing. In reach needs no order (auto-attack owns
   * it); wounded hulls keep the forced window's floor; the drill still
   * owns forming frames (the caller gates those). Never chases: the
   * walk is a closein to a firing position, never an attack order -
   * attack orders follow deserters out of the line and feed the grind
   * piecemeal, while a firing position holds the concave. Fires only
   * where nothing claimed, like the guard break above. Distances are
   * edge-based pixelsToGetInRange, the same vintage the forced
   * window (forcesDuelWindow) and the closing gate (closesDesignated)
   * read - one band, never two. */
  def shouldForceDesignated(
    isWarrior: Boolean,
    canMove: Boolean,
    advance: Boolean,
    mayFight: Boolean,
    drilling: Boolean,
    retreating: Boolean,
    totalHp: Int,
    designatedBeyondTiles: Double): Boolean =
    isWarrior && canMove && advance && mayFight && ! drilling && ! retreating &&
      totalHp >= KiteEngine.loadedPlantHp &&
      designatedBeyondTiles > 0.0 &&
      designatedBeyondTiles <= EngageAdvance.contactDuelTiles
}
