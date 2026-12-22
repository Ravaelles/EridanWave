package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.Maff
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
 * FIRST in Gather.perform and ahead of the combat brains in
 * Fight, so the generic retreat planner never owns the
 * frame the blade is already swinging through. Latched
 * until the blade is gone, so no retreat frames interleave
 * while a chasing Templar still owns the worker.
 * (Ported from f/step-a; the damage-memory constants below
 * carry over from its WorkerThreatFlee, which has no
 * counterpart in this tree - Gather's own threatened-mineral
 * logic stays as the wider safety net behind this leg.)
 */
object WorkerAvoidDT {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWorker

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWorker &&
      nearestTemplar(unit).exists(dt => inAvoidRange(unit.pixelDistanceEdge(dt) * Maff.inv32))

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Avoid radius, in edge tiles (owner order): a blade this
    * close to the miner owns the frame outright. */
  val avoidTiles: Double = 3.5

  /** Escape stride straight away from the blade, in tiles. */
  val fleeTiles: Double = 10.0

  /** Inside the avoid radius (pure tiles for the suite). */
  def inAvoidRange(distTiles: Double): Boolean =
    distTiles <= avoidTiles

  /** Damage-flee radius, in edge tiles (owner order, BetaStar
    * natural farm): a REMEMBERED blade this close to a freshly
    * damaged miner already owns the frame - the 3.5 close-range
    * trigger alone let unseen blades farm the line between
    * sightings. */
  val damageFleeTiles: Double = 8.0

  /** Damage-triggered flee (pure tiles/flags for the suite):
    * damaged within the memory window and the blade inside
    * the damage radius. */
  def damageFleeRange(distTiles: Double, damagedRecently: Boolean): Boolean =
    damagedRecently && distTiles <= damageFleeTiles

  /** Unseen-killer flee (pure flags for the suite): damaged
    * recently with nothing visible near - the killer is unseen,
    * so the worker runs for the hall ground instead of
    * gathering back into the swings. */
  def unseenDamageFlee(damagedRecently: Boolean, visibleFoeNear: Boolean): Boolean =
    damagedRecently && ! visibleFoeNear

  /** Damage memory window (from f/step-a WorkerThreatFlee). */
  val templarMemoryFrames: Int = 48

  /** Visible-foe near window for the unseen-damage read (tiles). */
  val visibleEnemyTiles: Double = 5.0

  private val fleeing = new Latch

  /** Latched flee (pure latch for the suite): caller computes
    * fires (avoid radius, damage radius, or unseen damage) and
    * releases (blade gone and quiet) - holds in between, so
    * no generic-retreat frames interleave while it owns the
    * worker. */
  def fleeLatched(workerId: Int, fires: Boolean, releases: Boolean): Boolean =
    fleeing(
      workerId,
      fires    = fires,
      releases = releases,
      initial  = fires)

  private def nearestTemplar(unit: FriendlyUnitInfo): Option[UnitInfo] =
    Maff.minBy(unit.matchups.enemies.filter(e =>
      e.alive && e.likelyStillThere && Protoss.DarkTemplar(e)))(unit.pixelDistanceEdge(_))

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWorker) return false

    val templar = nearestTemplar(unit)
    val distTiles = templar
      .map(unit.pixelDistanceEdge(_) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity)
    val damagedRecently =
      With.framesSince(unit.lastFrameTakingDamage) <= templarMemoryFrames
    val visibleFoeNear = unit.matchups.threats.exists(t =>
      t.visible && unit.tileDistanceEdge(t) <= visibleEnemyTiles)
    val fires = inAvoidRange(distTiles) ||
      damageFleeRange(distTiles, damagedRecently) ||
      (templar.isEmpty && unseenDamageFlee(damagedRecently, visibleFoeNear))
    val releases = templar.isEmpty && ! damagedRecently
    if ( ! fleeLatched(unit.id, fires, releases)) return false

    val dest = templar match {
      case Some(dt) => unit.pixel.project(dt.pixel, -fleeTiles * 32.0).walkablePixel
      // Unseen killer: rally to the hall ground instead of
      // gathering back into the swings. Baseless maps (UMS)
      // have no hall - stay put rather than dereference one.
      case None => With.geography.ourBases.headOption.map(_.heart.center).getOrElse(unit.pixel)
    }
    unit.agent.decision.set(dest)
    unit.agent.escalatePriority(TrafficPriorities.Dodge)
    Commander.move(unit)
    unit.agent.act("WorkerAvoidDT")

    true
  }
}
