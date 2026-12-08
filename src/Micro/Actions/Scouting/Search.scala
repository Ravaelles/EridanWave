package Micro.Actions.Scouting

import Micro.Actions.UnitControl
import Debugging.Visualizations.Forces
import Debugging.Visualizations.Views.Micro.ShowPathfinding
import Information.Geography.Pathfinding.PathfindProfile
import Information.Geography.Types.Base
import Lifecycle.With
import Mathematics.Physics.Gravity
import Mathematics.Points.Tile
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Coordination.Pathing.MicroPathing
import Micro.Heuristics.Potential
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?

object Search extends AbstractSearch {
  override protected val boredomFrames: Int = 24 * 30
}

object SearchWhenBored extends AbstractSearch {
  override protected val boredomFrames: Int = 24 * 3
}

abstract class AbstractSearch extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    With.geography.enemyBases.nonEmpty || unit.squadIntent.toScoutTiles.nonEmpty
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def isContainer: Boolean = true

  override def allowed(unit: FriendlyUnitInfo): Boolean =  With.geography.enemyBases.nonEmpty || unit.squadIntent.toScoutTiles.nonEmpty
  
  protected val boredomFrames: Int
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Workers that ignore the scout never pop smooth travel: it runs through
    // them toward the far terminus instead of stuttering on gravity
    // retargets. Real threats (and PreserveScout below) still take the
    // machinery path. The correction flag is borrowed for this one order
    // only, so machinery and flee keep clip, snap and noise afterwards.
    val scoutChasers = unit.matchups.threats.filter(t =>
      ! t.unitClass.isWorker || t.orderTarget.contains(unit))
    if (scoutChasers.isEmpty && ! unit.squadIntent.toScoutTiles.exists(_.explored)) {
      val correctXY = unit.squadIntent.shouldAdjustXY
      unit.squadIntent.shouldAdjustXY = false
      Commander.move(unit)
      unit.squadIntent.shouldAdjustXY = correctXY

      return UnitControl.claimedIf(! unit.ready)
    }

    def nearestNeutralBases(count: Int): Iterable[Base] = {
      With.geography.neutralBases
        .filterNot(_.zone.island)
        .sortBy(b =>
          b.townHallTile.groundPixels(With.scouting.enemyHome)
          - b.townHallTile.groundPixels(With.geography.home))
        .take(count)
    }

    val bannedTiles: Set[Tile] = ?(unit.flying,
      unit.squadIntent.toScoutTiles
        .filter(_.enemyRangeAir > 0)
        .toSet,
      unit.squadIntent.toScoutTiles
        .view
        .flatMap(_.base)
        .toSet
        .filter(b => b.isEnemy && b.scoutedByUs)
        .flatMap(_.harvestingTrafficTiles))

    val tilesToScout = unit.squadIntent.toScoutTiles
      .filter(tile =>
        With.grids.lastSeen.framesSince(tile) > boredomFrames
        && tile.buildableTerrain
        && tile.walkable
        && Micro.Targeting.SearchSpots.scoutTileReachable(unit.flying, With.paths.groundPathExists(unit.tile, tile))
        && (tile.enemyRangeAgainst(unit) <= 0 || ( unit.cloaked && ! tile.enemyDetected))
        && ! bannedTiles.contains(tile)
        && tile.base.forall(base =>
          ! base.owner.isEnemy
          || ! base.owner.isZerg
          || tile.creep
          || tile.tileDistanceFast(base.townHallArea.midpoint) < 9.0))
  
    if (tilesToScout.isEmpty) return UnitControl.Declined

    // Forced scout-through (owner order): a scout with chasers that still
    // has unscouted tiles ahead pushes through instead of turning - the
    // Citadel spotted under a Zealot's blades is worth more than the
    // probe. Logged outright, so the trace shows the sacrifice instead
    // of a silent travel.
    if (scoutChasers.nonEmpty) unit.agent.act("ForceScout")

    val force = tilesToScout.view.map(tile => Gravity(tile.center, With.grids.lastSeen.framesSince(tile))).map(_(unit.pixel)).reduce(_ + _)

    val target = unit.pixel.add(force.normalize(64.0).toPoint)
    // Live gate (owner order 2026-12-09, UMS roam stall): the nearest
    // unscouted tile can sit across a cliff the static math passes -
    // marching at it hangs the order on a wall. Take the nearest tile
    // the game's own pathfinder reaches; with none, decline instead
    // of issuing an order the hull can never complete.
    val ordered = tilesToScout.sortBy(_.center.pixelDistance(target))
    ordered.collectFirst { case tile if unit.hasLivePathTo(tile.center) => tile } match {
      case None => return UnitControl.Declined
      case Some(tile) => unit.agent.decision.set(tile.center)
    }

    val profile               = new PathfindProfile(unit.tile)
    profile.end               = Some(unit.agent.destinationNext().tile)
    profile.employGroundDist  = ! unit.flying
    profile.costRepulsion     = 5
    profile.repulsors         = MicroPathing.getPathfindingRepulsors(unit)
    profile.lengthMaximum     = Some(20)
    profile.unit              = Some(unit)
    profile.alsoUnwalkable    = bannedTiles
    profile.debug             = ShowPathfinding.inUse && unit.selected
    val path                  = profile.find

    if (unit.zone == unit.agent.destinationNext().zone && ! unit.zone.edges.exists(_.contains(unit.pixel))) {
      unit.agent.forces(Forces.travel)  = Potential.towards(unit, MicroPathing.getWaypointAlongTilePath(unit, path).getOrElse(unit.agent.destinationNext()))
      unit.agent.forces(Forces.threat)  = Potential.hardAvoidThreatRange(unit)
      unit.agent.forces(Forces.pushing) = unit.velocity.normalize(0.5)
      unit.agent.forceWaypoint(MicroPathing.getWaypointInDirection(unit, unit.agent.forces.sum.radians))
    } else {
      MicroPathing.tryMovingAlongTilePath(unit, path)
    }
    Commander.move(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}

