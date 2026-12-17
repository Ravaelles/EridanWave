package Tactic.Squads.Decisions

import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.BehaviorContract
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Latch

/**
 * FixRetreat (owner order): a hull walking a retreat farther
 * than three tiles from its nearest land friend is misrouted -
 * its road leads through the enemy it fled (a High Templar
 * walked straight into the army that found it and died). The
 * fix turns the hull back to that friend and holds until it
 * stands within one tile. Entry and release are a latched
 * pair (rule 10): entry past three, release inside one, never
 * on the entry edge. Fliers never read it - their roads pass
 * over armies by right.
 *
 * One seam for both retreat writers (owner order, Steamhammer
 * two-Zealot scatter): the march terminus and the micro
 * retreat planner both ask here for the latch and the nearest
 * friend - the nearest living warrior squadmate, never a
 * worker, never home. Before this, the micro planner ran its
 * own road to the main base while the march recalled to the
 * pack, and a trailing hull traded the two destinations
 * every few frames into a lone death.
 */
object FixRetreat extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Isolation entry, in tiles: past this from the nearest
    * land friend the retreat walk is declared misrouted. */
  val isolateTiles: Double = 3.0

  /** Arrival release, in tiles: inside this of the nearest
    * land friend the fix lets go. */
  val arriveTiles: Double = 1.0

  /** Needs the fix (pure tiles for the suite). */
  def needsReturn(distToNearestFriendTiles: Double): Boolean =
    distToNearestFriendTiles > isolateTiles

  /** Arrived (pure tiles for the suite). */
  def arrived(distToNearestFriendTiles: Double): Boolean =
    distToNearestFriendTiles < arriveTiles

  private val returnHold = new Latch

  /** Latched fix (per-unit state): entry past three, release
    * inside one - one road back instead of trading destinations
    * on the entry edge. Ticked by both retreat writers with the
    * same nearest-friend distance, so the memory agrees. */
  def holdReturn(unitId: Int, distToNearestFriendTiles: Double): Boolean =
    returnHold(
      unitId,
      fires    = needsReturn(distToNearestFriendTiles),
      releases = arrived(distToNearestFriendTiles),
      initial  = needsReturn(distToNearestFriendTiles))

  /** Nearest friend (thin game seam): the closest living warrior
    * squadmate, land hulls only - fliers never read the fix, and
    * workers never steer a retreat. Returns (pixel, distTiles). */
  def nearestFriend(unit: FriendlyUnitInfo, squad: Tactic.Squads.Squad): Option[(Pixel, Double)] =
    if (unit.flying) None
    else Maff.minBy(squad.units.view.filter(o => o != unit && o.alive && ! o.flying && o.unitClass.isWarrior))(
      o => unit.pixelDistanceCenter(o.pixel))
      .map(friend => (friend.pixel, unit.pixelDistanceCenter(friend.pixel) * Maff.inv32))
}
