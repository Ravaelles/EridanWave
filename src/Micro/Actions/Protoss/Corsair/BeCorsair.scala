package Micro.Actions.Protoss.Corsair

import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import ProxyBwapi.UnitTracking.AliveEnemyTargets

/**
 * Corsair driver (slice port of the old branch's CorsairBrain
 * chain): runs in Agent.execute below Combat.tryDodge and above
 * intent/Fight - ranged-threat flee first (survival outranks
 * hunting), then hunt mutalisks/scourge, then overlords, when
 * the hull is at least half whole. No prey known: unclaimed,
 * the squad chain below relocates it as before. Dance geometry
 * and spread/scout-expansions legs stay with the old branch for
 * now (noted residual, see commit).
 */
object BeCorsair {

  /** Flee focus collection radius, in tiles. */
  val fleeFocusTiles: Double = 10.0

  /** Flee focus hull count: the three nearest guns set the run. */
  val fleeFocusFoes: Int = 3

  /** Turn distance by hull state: dying hulls turn at ten tiles,
    * fresh ones skate at three. */
  def fleeTurnTiles(healthFraction: Double): Double =
    if (healthFraction < 0.35) 10.0 else 3.0

  def fleeApplies(healthFraction: Double, nearestThreatTiles: Double): Boolean =
    nearestThreatTiles <= fleeTurnTiles(healthFraction)

  /** Flee focus (pure pixels for the suite): centroid of the
    * three nearest foes inside ten tiles; none in range, no flee. */
  def fleeFocus(ownPixel: Pixel, foePixels: Seq[Pixel]): Option[Pixel] = {
    val near = foePixels
      .filter(p => ownPixel.pixelDistance(p) <= fleeFocusTiles * 32.0)
      .sortBy(p => ownPixel.pixelDistance(p))
      .take(fleeFocusFoes)
    if (near.isEmpty) None else Some(Maff.centroid(near))
  }

  /** Hunt gate (pure flags for the suite): prey known and at
    * least half a hull. */
  def huntApplies(healthFraction: Double, preyPresent: Boolean): Boolean =
    preyPresent && healthFraction >= 0.5

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Corsair(unit) || ! unit.ready) return false

    val healthFraction = unit.totalHealth.toDouble / Math.max(1, unit.unitClass.maxTotalHealth)

    // Ranged-threat flee first: break off inside gun reach.
    val threats = unit.matchups.enemies.view.filter(e =>
      e.alive && AliveEnemyTargets.isValidTargetFor(unit, e) && e.canAttack(unit)).toSeq
    val nearestThreatTiles = threats.view
      .map(e => unit.pixelDistanceEdge(e) * Maff.inv32)
      .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
    if (fleeApplies(healthFraction, nearestThreatTiles)) {
      fleeFocus(unit.pixel, threats.map(_.pixel)).foreach(focus => {
        val dest = focus.project(unit.pixel, focus.pixelDistance(unit.pixel) + 10 * 32.0).clamp(32)
        unit.agent.act("BeCorsair")
        unit.agent.decision.set(dest)
        Commander.move(unit)
      })

      return true
    }

    // Hunt: mutalisks/scourge first, then overlords.
    val prey =
      Maff.minBy(unit.matchups.enemies.view.filter(e =>
        e.alive && AliveEnemyTargets.isValidTargetFor(unit, e)
          && e.isAny(Zerg.Mutalisk, Zerg.Scourge)))(e => unit.pixelDistanceEdge(e))
        .orElse(Maff.minBy(unit.matchups.enemies.view.filter(e =>
          e.alive && AliveEnemyTargets.isValidTargetFor(unit, e) && Zerg.Overlord(e)))(e => unit.pixelDistanceEdge(e)))
    if (huntApplies(healthFraction, prey.isDefined)) {
      unit.agent.act("BeCorsair")
      unit.agent.decision.set(prey.get.pixel)
      Commander.attackMove(unit)

      return true
    }

    false
  }
}
