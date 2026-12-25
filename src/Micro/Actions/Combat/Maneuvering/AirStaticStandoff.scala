package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Latch

/**
 * Static-AA standoff for Observers (owner order, Beta Star
 * observer): no eye ever closes inside 8 tiles of an enemy gun
 * building it is not deliberately engaging - the latch engages
 * at eight, holds through the band, and releases past twelve, so
 * no leg flaps the hull on the line. A hull whose designated
 * victim IS the gun stays free to spend it. The escape walks the
 * centroid of every gun in the release band out at once (never
 * the nearest gun of the frame), six tiles straight out with a
 * two-tile random square on top.
 * Scope (review fix): the sole production caller is BeDetector.
 * Other flyers keep their own statics doctrine (Corsair spore
 * dance holds 3-5 tiles from a covered overlord by design;
 * wiring this 8-tile rule over them would break the dance), so
 * the old "every air unit" claim is retired until a caller with
 * defined precedence lands.
 * (Ported from EriWave2; BehaviorContract registration is this
 * tree's BeDetector call site instead.)
 */
object AirStaticStandoff {

  /** Latch engage, in tiles: inside this of a gun building the rule owns the frame. */
  val engageTiles: Double = 8.0

  /** Latch release, in tiles: past this the hull is free again. */
  val releaseTiles: Double = 12.0

  private val keepOff = new Latch

  /**
   * Keep-off latch (pure tiles plus per-unit state for the suite,
   * owner order): engages at eight, holds through the band,
   * releases past twelve. Fresh ids start disengaged outside eight.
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

  /** Escape anchor (pure pixels): the centroid of the threatening guns. */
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
    // designated victim IS the gun spends it - the veto owns
    // transit frames, never a duel the targeting ladder chose.
    val designatedId = unit.agent.toAttack.filter(_.alive).map(_.id)
    val guns = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isBuilding && e.unitClass.attacksAir &&
        ! designatedId.contains(e.id))
    Maff.minBy(guns)(_.pixelDistanceEdge(unit)).exists(gun => {
      if (keepOffLatched(unit.id, unit.pixelDistanceEdge(gun) * Maff.inv32)) {
        unit.agent.act("AirStaticStandoff")
        val pack = guns.view.filter(g =>
          unit.pixelDistanceEdge(g) <= anchorTiles * 32.0).map(_.pixel).toSeq
        val anchor = escapeAnchor(pack).getOrElse(gun.pixel)
        val dest = CornerAntiStuckGuard.guard(
          fallback(unit.pixel, anchor, randomJitterPx(), randomJitterPx()),
          With.mapPixelWidth,
          With.mapPixelHeight)
        unit.agent.decision.set(dest)
        Commander.move(unit)
        true
      } else false
    })
  }
}
