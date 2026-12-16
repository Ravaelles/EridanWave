package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import Micro.Coordination.Pushing.TrafficPriorities
import Micro.Actions.Combat.Decisioning.Kiting.KiteEscape
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Shared back of unseen killers (numbers pure, steering game-coupled):
 * burrowed Lurkers and cloaked Dark Templar kill from positions we can
 * remember but not shoot, so walking the march or the duel through them
 * feeds the line for nothing. One home so the children cannot drift
 * apart on where safety starts: the nearest remembered killer inside
 * its radius turns the unit around, anything else keeps its orders.
 */
object AvoidUnseenKillers extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def shouldAvoid(distTiles: Double, radiusTiles: Double): Boolean =
    distTiles < radiusTiles

  /** Raw escape point, straight away from the killer. */
  def awayFrom(own: Pixel, killer: Pixel, tiles: Double): Pixel =
    own.project(killer, -tiles * 32.0)

  /** Nearest remembered killer of the given kind, visible ones excluded (they are fought, not fled). */
  def nearestKiller(unit: FriendlyUnitInfo, isKiller: UnitInfo => Boolean): Option[UnitInfo] =
    Maff.minBy(unit.matchups.threats.filter(t =>
      t.likelyStillThere && ! t.visible && isKiller(t)))(
      unit.pixelDistanceEdge(_))

  /** Nearest killer seen or not (memories and contacts both kill); the caller gates the answer on visibility. */
  def nearestKillerSeen(unit: FriendlyUnitInfo, isKiller: UnitInfo => Boolean): Option[UnitInfo] =
    Maff.minBy(unit.matchups.threats.filter(t =>
      t.likelyStillThere && isKiller(t)))(
      unit.pixelDistanceEdge(_))

  /**
   * Shared dodge: ground hulls that cannot fly outrun the memory
   * instead of standing in it - line warriors and workers alike
   * (owner order: workers flee blades too, at their wider radii
   * from AvoidDarkTemplar). Flyers pass over both killers
   * untouched.
   */
  def fleeFrom(unit: FriendlyUnitInfo, killer: UnitInfo, radiusTiles: Double, fleeTiles: Double, label: String): Boolean = {
    if (unit.flying) return false
    if ( ! shouldAvoid(unit.tileDistanceEdge(killer), radiusTiles)) return false

    val away = awayFrom(unit.pixel, killer.pixel, fleeTiles).walkablePixel
    unit.agent.forceTo(reasonableAway(unit, killer.pixel, away, fleeTiles))
    unit.agent.escalatePriority(TrafficPriorities.Dodge)
    Commander.move(unit)
    unit.agent.act(label)

    true
  }

  /**
   * Run-spot verdict (owner order, Drag_v_Zeal): the straight-away
   * point reads the one flee verdict first - walkable, off the walls,
   * off the resources, off the cluster middles, with somewhere to
   * walk onward. A banned straight point fans the ring at the same
   * stride for the farthest reasonable ray instead; an all-banned fan
   * keeps the raw point (standing under an unseen blade is dying, a
   * pocket is only maybe dying).
   */
  def reasonableAway(unit: FriendlyUnitInfo, foePx: Pixel, away: Pixel, fleeTiles: Double): Pixel = {
    val medoids = IsReasonablePositionToRun.clusterMedoids
    // Candidate-local nets (owner order): the straight point and the
    // ring rays stand up to a stride away, so each reads the minerals
    // around itself - a hull-local net misses the pocket the candidate
    // sits in and vetoes on pockets the candidate never visits.
    def reasonable(p: Pixel): Boolean = {
      val (minerals, geysers) = IsReasonablePositionToRun.netsAround(p.tile, IsReasonablePositionToRun.lookupRadiusTiles)
      IsReasonablePositionToRun.check(p, foePx, (_: Tile).walkable, minerals, geysers, medoids)
    }
    if (reasonable(away)) return away

    (0 until KiteEscape.scanDirs).view
      .map(i => unit.pixel.radiateRadians(i * 2 * math.Pi / KiteEscape.scanDirs, fleeTiles * 32.0).walkablePixel)
      .filter(reasonable)
      .reduceOption((a, b) => if (a.pixelDistance(foePx) >= b.pixelDistance(foePx)) a else b)
      .getOrElse(away)
  }

  /** Convenience: find and flee in one call for the child brains. */
  def avoid(unit: FriendlyUnitInfo, isKiller: UnitInfo => Boolean, radiusTiles: Double, fleeTiles: Double, label: String): Boolean =
    nearestKiller(unit, isKiller).exists(killer => fleeFrom(unit, killer, radiusTiles, fleeTiles, label))
}
