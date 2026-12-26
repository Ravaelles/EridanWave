package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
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
 *
 * Hard gate + rally destination (owner order 2026-12-26, DaQin
 * trace: workers fled the main-base region straight under the
 * enemy army): AvoidDT never fires without a remembered blade
 * inside seven edge tiles, and the run goes to the nearest own
 * base heart - inside the base, behind the army - never along
 * the raw away-ray from the blade, which pointed out of the
 * base whenever the blade came from the home side.
 */
object WorkerAvoidDT {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.isWorker

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.isWorker && firesFor(unit, nearestTemplar(unit))

  def exitCondition(unit: FriendlyUnitInfo): Boolean =
    releasesFor(unit, nearestTemplar(unit))

  /** Fires expression shared by run() and enterCondition (rule 3:
    * one truth - the predicates describe the leg as it runs,
    * hard gate included; review fix 2026-12-26). */
  private def firesFor(unit: FriendlyUnitInfo, templar: Option[UnitInfo]): Boolean = {
    val distTiles = templar.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    avoidGateApplies(distTiles) &&
      (inAvoidRangeFor(distTiles, isBuilder(unit)) || damageFleeRange(distTiles, damagedRecently(unit)))
  }

  /** Releases expression shared by run() and exitCondition:
    * distance-only (review fix) - the old `&& !damagedRecently`
    * kept latched workers fleeing OUTSIDE the hard gate for the
    * whole damage-memory window, contradicting the gate's "never
    * fires without a blade inside seven tiles". One truth: inside
    * the gate the latch may hold, outside it always releases. */
  private def releasesFor(unit: FriendlyUnitInfo, templar: Option[UnitInfo]): Boolean = {
    val distTiles = templar.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    templar.isEmpty || distTiles > avoidGateTiles
  }

  private def damagedRecently(unit: FriendlyUnitInfo): Boolean =
    With.framesSince(unit.lastFrameTakingDamage) <= templarMemoryFrames

  /** Avoid radius, in edge tiles (owner order): a blade this
    * close to the miner owns the frame outright. */
  val avoidTiles: Double = 3.5

  /** Builder avoid radius, in edge tiles (owner order
    * 2026-12-26): a probe travelling to a build site turns a full
    * tile earlier than a miner - it walks a fixed road past
    * wherever the blade waits, and dying en route to a forbidden
    * site was the DaQin trace shape. */
  val builderAvoidTiles: Double = 4.5

  /** Avoid read by duty (pure tiles for the suite). */
  def inAvoidRangeFor(distTiles: Double, isBuilder: Boolean): Boolean =
    distTiles <= (if (isBuilder) builderAvoidTiles else avoidTiles)

  /** Builder read: assigned to build (or already constructing) -
    * the site-bound road gets the wider berth above. */
  def isBuilder(unit: FriendlyUnitInfo): Boolean =
    ! unit.intent.toBuild.isEmpty || unit.constructing

  /** Hard gate radius, in edge tiles (owner order 2026-12-26):
    * no remembered blade inside seven tiles, no AvoidDT at all -
    * the old unseen-damage branch ran workers across the map on
    * damage alone, into the enemy army. */
  val avoidGateTiles: Double = 7.0

  /** Hard gate read (pure tiles for the suite). */
  def avoidGateApplies(distTiles: Double): Boolean =
    distTiles <= avoidGateTiles

  /** Escape stride straight away from the blade, in tiles
    * (fallback when no own base exists to rally to). */
  val fleeTiles: Double = 10.0

  /** Flee destination (pure pixels for the suite): the nearest own
    * base heart that actually improves separation from the blade
    * (farther from the blade than the worker is) - rally inside
    * the base instead of along the raw away-ray. A blade camping
    * the nearest heart disqualifies it (review fix 2026-12-26);
    * no improving heart (or no base known): the away-ray stands. */
  def fleeDest(own: Pixel, dtPixel: Pixel, baseHearts: Seq[Pixel]): Pixel = {
    val away = own.project(dtPixel, -fleeTiles * 32.0)
    val ownBladeDist = own.pixelDistance(dtPixel)
    baseHearts.view
      // >= (review fix): a worker standing ON its own heart (equal
      // distance) keeps that heart - strict > disqualified it and
      // rallied the miner to a far expansion instead.
      .filter(heart => heart.pixelDistance(dtPixel) >= ownBladeDist)
      .reduceOption((a, b) => if (own.pixelDistance(a) <= own.pixelDistance(b)) a else b)
      .getOrElse(away)
  }

  /** Inside the avoid radius (pure tiles for the suite). */
  def inAvoidRange(distTiles: Double): Boolean =
    distTiles <= avoidTiles

  /** Damage-flee radius, in edge tiles (owner order, BetaStar
    * natural farm): a REMEMBERED blade this close to a freshly
    * damaged miner already owns the frame - the 3.5 close-range
    * trigger alone let unseen blades farm the line between
    * sightings. Radius EQUALS the hard gate (review fix): the old
    * 8.0 was unreachable past the 7-tile gate while suites pinned
    * it as if effective - one number, one truth. */
  val damageFleeTiles: Double = avoidGateTiles

  /** Damage-triggered flee (pure tiles/flags for the suite):
    * damaged within the memory window and the blade inside
    * the damage radius. */
  def damageFleeRange(distTiles: Double, damagedRecently: Boolean): Boolean =
    damagedRecently && distTiles <= damageFleeTiles

  /** Damage memory window (from f/step-a WorkerThreatFlee). */
  val templarMemoryFrames: Int = 48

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
    if ( ! unit.isWorker) return false

    val templar = nearestTemplar(unit)
    // Hard gate first (owner order 2026-12-26): without a remembered
    // blade inside seven edge tiles this leg never fires - no
    // unseen-damage branch, no far remembered blade dragging the
    // line off the minerals. Gather's own threatened logic behind
    // it keeps the wider safety net.
    if ( ! fleeLatched(unit.id, firesFor(unit, templar), releasesFor(unit, templar))) return false

    // Rally to the nearest own base heart, inside the base behind
    // the army - never along the raw away-ray, which pointed out
    // of the base whenever the blade raided from the home side
    // (DaQin trace: workers driven straight under the enemy army).
    // Baseless maps (UMS) keep the away-ray fallback in fleeDest.
    val dest = fleeDest(unit.pixel,
      templar.map(_.pixel).getOrElse(unit.pixel),
      With.geography.ourBases.map(_.heart.center)).walkablePixel
    unit.agent.decision.set(dest)
    unit.agent.escalatePriority(TrafficPriorities.Dodge)
    Commander.move(unit)
    unit.agent.act("AvoidDT")

    true
  }
}
