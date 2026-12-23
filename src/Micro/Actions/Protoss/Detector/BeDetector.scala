package Micro.Actions.Protoss.Detector

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Latch

/**
 * Detector driver (slice port of the old branch's BeDetector):
 * eyes never belonged in Fight - they cannot shoot, so a combat
 * chain dispatching on them is a category error. This runs in
 * Agent.execute below Combat.tryDodge and above intent/Fight:
 * static-gun keep-off first (latched 8 in / 12 out, owner order
 * from BetaStar), then fast-hunter flee, then army escort, then
 * the forward scout post (10 past the foremost hull, Zerg leash
 * 7 off the pack centroid). Unclaimed frames fall through to the
 * existing chain (Spot/Recharge/Combat duties stay there for now);
 * UMS endgame roam stays with UmsSearch (warriors only).
 */
object BeDetector {

  /** Static-gun keep-off entry, in edge tiles. */
  val gunKeepOffTiles: Double = 8.0

  /** Static-gun keep-off release, in edge tiles (hysteresis band). */
  val gunReleaseTiles: Double = 12.0

  /** Fast-hunter flee radius, in edge tiles. */
  val hunterFleeTiles: Double = 11.0

  /** Escort claim radius to the nearest friendly warrior, in tiles. */
  val escortTiles: Double = 12.0

  /** Forward scout post distance past the foremost hull, in tiles. */
  val scoutForwardTiles: Double = 10.0

  /** Zerg leash: scout post never leaves this many tiles of the pack
    * centroid against Zerg (scourge/mutalisk answers). */
  val scoutLeashTiles: Double = 7.0

  /** Hold-in-place radius around a post, in tiles. */
  val postHoldTiles: Double = 2.0

  def gunFires(distTiles: Double): Boolean = distTiles < gunKeepOffTiles

  def gunReleases(distTiles: Double): Boolean = distTiles >= gunReleaseTiles

  def hunterFleeApplies(distTiles: Double): Boolean = distTiles <= hunterFleeTiles

  def escortApplies(nearestWarriorTiles: Double): Boolean = nearestWarriorTiles <= escortTiles

  def holdsPost(distTiles: Double): Boolean = distTiles <= postHoldTiles

  /** Scout post (pure pixels for the suite): ten past the foremost
    * hull toward the foe centroid, leashed vs Zerg. */
  def scoutPost(foremost: Pixel, foeCentroid: Pixel, packCentroid: Pixel, vsZerg: Boolean): Pixel = {
    val anchor = foremost.project(foeCentroid, scoutForwardTiles * 32.0)
    if (vsZerg && anchor.pixelDistance(packCentroid) > scoutLeashTiles * 32.0)
      packCentroid.project(anchor, scoutLeashTiles * 32.0)
    else anchor
  }

  private val gunLatch = new Latch

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit) || ! unit.canMove || ! unit.ready) return false

    // Static guns first: no eye closes inside eight tiles of an
    // anti-air gun that can hit it; the latch owns the 8-12 band.
    val nearestGun = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.unitClass.isBuilding && e.canAttack(unit)))(e => unit.pixelDistanceEdge(e))
    val gunTiles = nearestGun.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val gunHold = gunLatch(unit.id, gunFires(gunTiles), gunReleases(gunTiles))
    if (gunHold && nearestGun.isDefined) {
      val gun = nearestGun.get.pixel

      return claimMove(unit, gun.project(unit.pixel, gun.pixelDistance(unit.pixel) + 4 * 32.0).clamp(32))
    }

    // Fast hunters: a seen eye inside eleven tiles runs to the pack.
    val pack = friendlyWarriors(unit)
    val hunterNear = unit.matchups.enemies.exists(e =>
      e.alive && e.canAttack(unit)
        && e.isAny(Zerg.Scourge, Zerg.Mutalisk, Terran.Wraith, Protoss.Corsair)
        && hunterFleeApplies(unit.pixelDistanceEdge(e) * Maff.inv32))
    if (hunterNear && pack.nonEmpty) {
      return claimMove(unit, Maff.centroid(pack.view.map(_.pixel)))
    }

    // Army escort: glue to the pack centroid while warriors are near.
    val nearestWarriorTiles = pack.view
      .map(u => unit.pixelDistanceEdge(u) * Maff.inv32)
      .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
    if (escortApplies(nearestWarriorTiles)) {
      val post = Maff.centroid(pack.view.map(_.pixel))

      return claimPost(unit, post)
    }

    // Forward scout: safe eye, known foes - hold ten past the front.
    val foes = With.units.enemy.view.filter(e => e.alive && e.likelyStillThere).map(_.pixel).toSeq
    if (pack.nonEmpty && foes.nonEmpty) {
      val foeCentroid = Maff.centroid(foes)
      val foremost = Maff.minBy(pack)(_.pixelDistanceEdge(foeCentroid)).get
      val post = scoutPost(foremost.pixel, foeCentroid, Maff.centroid(pack.view.map(_.pixel)), With.enemies.exists(_.isZerg))

      return claimPost(unit, post)
    }

    false
  }

  private def friendlyWarriors(unit: FriendlyUnitInfo): Seq[FriendlyUnitInfo] =
    unit.squad
      .map(_.units.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)
      .getOrElse(With.units.ours.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)

  private def claimMove(unit: FriendlyUnitInfo, dest: Pixel): Boolean = {
    unit.agent.act("BeDetector")
    unit.agent.decision.set(dest)
    Commander.move(unit)

    true
  }

  private def claimPost(unit: FriendlyUnitInfo, post: Pixel): Boolean = {
    unit.agent.act("BeDetector")
    if (holdsPost(unit.pixelDistanceCenter(post) * Maff.inv32)) {
      Commander.hold(unit)
    } else {
      unit.agent.decision.set(post)
      Commander.move(unit)
    }

    true
  }
}
