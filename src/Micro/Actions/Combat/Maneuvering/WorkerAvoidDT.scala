package Micro.Actions.Combat.Maneuvering

import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import Micro.Coordination.Pushing.TrafficPriorities
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * Worker avoid-DT (owner order, BetaStar mineral-line
 * massacre): DEDICATED max-priority flee - an enemy Templar
 * inside 3.5 tiles (edge) of a worker runs it straight away,
 * remembered blades included while likely still there. Sits
 * FIRST in Gather.perform and ahead of WorkerDarkTemplarFlee
 * in Fight, so the generic retreat planner never owns the
 * frame the blade is already swinging through. Latched
 * until the blade is gone, so no retreat frames interleave
 * while a chasing Templar still owns the worker.
 * The older WorkerDarkTemplarFlee (visible-or-fresh 3.0 entry
 * plus hot-line evacuation) stays for the bands this leg
 * does not claim.
 */
object WorkerAvoidDT extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWorker

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWorker &&
      nearestTemplar(unit).exists(dt => inAvoidRange(unit.pixelDistanceEdge(dt) * Maff.inv32))

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Avoid radius, in edge tiles (owner order): a blade this
    * close to the miner owns the frame outright. */
  val avoidTiles: Double = 3.5

  /** Release radius, in edge tiles (owner order band): the
    * straight run holds past the entry edge by a full tile. */
  val releaseTiles: Double = 4.5

  /** Escape stride straight away from the blade, in tiles. */
  val fleeTiles: Double = 10.0

  /** Inside the avoid radius (pure tiles for the suite). */
  def inAvoidRange(distTiles: Double): Boolean =
    distTiles <= avoidTiles

  /** Past the release radius (pure tiles for the suite). */
  def released(distTiles: Double): Boolean =
    distTiles > releaseTiles

  private val fleeing = new Latch

  /** Latched flee (pure latch for the suite): fires inside
    * the avoid radius and holds until the blade is GONE -
    * past the old release band a chasing Templar still owns
    * the worker, so no generic-retreat frames interleave. */
  def fleeLatched(workerId: Int, distTiles: Double, templarGone: Boolean): Boolean =
    fleeing(
      workerId,
      fires    = inAvoidRange(distTiles),
      releases = templarGone,
      initial  = inAvoidRange(distTiles))

  private def nearestTemplar(unit: FriendlyUnitInfo): Option[UnitInfo] =
    Maff.minBy(unit.matchups.enemies.filter(e =>
      e.alive && e.likelyStillThere && Protoss.DarkTemplar(e)))(unit.pixelDistanceEdge(_))

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWorker) return false

    val templar = nearestTemplar(unit)
    val distTiles = templar
      .map(unit.pixelDistanceEdge(_) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity)
    if ( ! fleeLatched(unit.id, distTiles, templarGone = templar.isEmpty)) return false

    templar.exists(dt => {
      val away = unit.pixel.project(dt.pixel, -fleeTiles * 32.0).walkablePixel
      unit.agent.forceTo(away)
      unit.agent.escalatePriority(TrafficPriorities.Dodge)
      Commander.move(unit)
      unit.agent.act("WorkerAvoidDT")

      true
    })
  }
}
