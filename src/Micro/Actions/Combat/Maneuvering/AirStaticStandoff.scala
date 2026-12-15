package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Latch

/**
 * Static-AA standoff, one supreme rule for every air unit (owner order,
 * Beta Star observer): no flyer ever closes inside 8 tiles of an enemy
 * gun building it is not deliberately engaging - observers, Corsairs,
 * Arbiters and Carriers alike. The latch engages at eight, holds
 * through the band, and releases past twelve, so no leg flaps the
 * hull on the line. A hull whose designated victim IS the gun stays
 * free to spend it (the capped Corsair on a spore wall, a Carrier
 * answering a Cannon): the veto owns transit frames, never a duel.
 * The fallback runs six tiles straight out with a two-tile random
 * square on top, so two eyes on the same ray do not stack and mill.
 * Transports keep the Shuttle discipline (a second movement owner
 * flaps the ride): BeFlier never sends them here.
 */
object AirStaticStandoff extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.flying && ! unit.unitClass.isBuilding

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.flying && ! unit.unitClass.isBuilding

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Latch engage, in tiles: inside this of a gun building the rule owns the frame. */
  val engageTiles: Double = 8.0

  /** Latch release, in tiles: past this the hull is free again. */
  val releaseTiles: Double = 12.0

  private val keepOff = new Latch

  /**
   * Keep-off latch (pure tiles plus per-unit state for the suite, owner
   * order): engages at eight, holds through the band, releases past
   * twelve. Fresh ids start disengaged outside eight.
   */
  def keepOffLatched(unitId: Int, nearestDistTiles: Double): Boolean =
    keepOff(
      unitId,
      fires = nearestDistTiles <= engageTiles,
      releases = nearestDistTiles > releaseTiles,
      initial = nearestDistTiles <= engageTiles)

  /** Fallback leg, in tiles: straight out from the gun. */
  val fallbackTiles: Double = 6.0

  /** Guns counted for the escape anchor, in tiles: the release band -
    * a gun joining past it re-aims the walk instead of trading it. */
  val anchorTiles: Double = 12.0

  /** Escape anchor (pure pixels): the centroid of the threatening guns.
    * Fleeing the nearest gun re-picks the walk every frame between
    * overlapping coverage - the hull mills in place instead of leaving
    * (BetaStar observer between two cannons). The centroid commits one
    * walk out of every ring at once; the latch below still owns the
    * engage/release timing. */
  def escapeAnchor(guns: Seq[Pixel]): Option[Pixel] =
    if (guns.isEmpty) None else Some(Maff.centroid(guns))

  /** Random square half-side, in tiles: the fallback lands inside +- this. */
  val jitterTiles: Double = 2.0

  def fallback(own: Pixel, threat: Pixel, jitterXpx: Double, jitterYpx: Double): Pixel =
    own.project(threat, -fallbackTiles * 32.0).add(jitterXpx.toInt, jitterYpx.toInt)

  /** Jitter draw, injectable for suites: production rolls Math.random. */
  def randomJitterPx(rand: () => Double = Math.random): Double =
    (rand() * 2 - 1) * jitterTiles * 32.0

  def act(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.flying || unit.unitClass.isBuilding) return false

    // Deliberate engagements stay free (owner order): a hull whose
    // designated victim IS the gun spends it - the capped Corsair on
    // a spore wall, a Carrier answering a Cannon. The veto owns
    // transit frames, never a duel the targeting ladder chose.
    val designatedId = unit.agent.toAttack.filter(_.alive).map(_.id)
    val guns = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isBuilding && e.unitClass.attacksAir &&
        ! designatedId.contains(e.id))
    // Committed escape (owner order, BetaStar observer): the walk flees
    // the centroid of every gun in the release band, never the nearest
    // gun of the frame - re-picking the nearest mills the hull between
    // overlapping rings instead of walking it out of both.
    Maff.minBy(guns)(_.pixelDistanceEdge(unit)).exists(gun => {
      if (keepOffLatched(unit.id, unit.pixelDistanceEdge(gun) * Maff.inv32)) {
        unit.cherryVisUnitLog("AirStaticStandoff")
        val pack = guns.view.filter(g =>
          unit.pixelDistanceEdge(g) <= anchorTiles * 32.0).map(_.pixel).toSeq
        val anchor = escapeAnchor(pack).getOrElse(gun.pixel)
        val dest = CornerAntiStuckGuard.guard(
          fallback(unit.pixel, anchor, randomJitterPx(), randomJitterPx()),
          With.mapPixelWidth,
          With.mapPixelHeight)
        unit.agent.forceTo(dest)
        Commander.move(unit)
        true
      } else false
    })
  }
}
