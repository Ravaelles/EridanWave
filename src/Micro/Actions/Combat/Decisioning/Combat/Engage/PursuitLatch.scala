package Micro.Actions.Combat.Decisioning.Combat.Engage

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Formation.FormationHold
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?
import Utilities.Latch

/**
 * Pursuit latch (owner order): once the line breaks for a target past
 * the pursuit horizon it stays broken until contact or incoming fire.
 * Without the memory the cap edge itself becomes the new standoff -
 * the line holds at twelve tiles instead of twenty-five and the dummy
 * still never dies. A live enemy pressing the pack is never pursued:
 * let them walk into the dressed line instead of meeting them halfway.
 * Pressing reads pack-relative (toward the centroid), never per-hull.
 * One latch per game (auto-registered, keyed by unit), one pure vote
 * (suite) - CombatEngagement sequences, never remembers.
 */
object PursuitLatch {

  private val pursuit = new Latch

  /**
   * Pursuit vote (pure flags for the suite): fires past the horizon
   * with a placed pack and no pack-ward press; releases back in
   * release range, on cooling threats or on contact.
   */
  def vote(
    beyondPursuit: Boolean,
    packPlaced: Boolean,
    pressingPack: Boolean,
    inRelease: Boolean,
    threatsCooling: Boolean,
    engagedUpon: Boolean): (Boolean, Boolean) =
    (beyondPursuit && packPlaced && ! pressingPack,
      inRelease || threatsCooling || engagedUpon)

  /** Thin seam: reads the world, the vote feeds the latch. */
  def pursuing(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val packCentroid = unit.squad.map(squad =>
      ?(unit.flying, squad.centroidAir, squad.centroidGround))
    // Nobody gets left behind: the line walks a dummy down together,
    // so the pursuit waits until every warrior holds a slot - a
    // straggler chasing alone is the snake, and its slotless hold
    // already covers its feet until the arc has room.
    val unplacedWarriors = unit.squad.map(_.units.count(u =>
      u.alive && u.unitClass.isWarrior && u.formationEngage.isEmpty)).getOrElse(0)
    val (fires, releases) = vote(
      combat.target.exists(t =>
        unit.pixelsToGetInRange(t) > FormationHold.holdPursuitTiles * 32.0),
      unplacedWarriors == 0,
      combat.target.exists(t =>
        t.visible && packCentroid.exists(t.speedApproaching(_) > 0)),
      combat.target.forall(t =>
        unit.pixelsToGetInRange(t) <= FormationHold.holdReleaseTiles * 32.0),
      unit.matchups.threatsInRange.exists(_.cooldownLeft > 0),
      unit.matchups.engagedUpon)
    pursuit(unit.id, fires, releases)
  }
}
