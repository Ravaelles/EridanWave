package Micro.Actions.Protoss

import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import ProxyBwapi.UnitTracking.AliveEnemyTargets

/**
 * Scout shield-critical flee (owner order 2026-12-23): Scouts are
 * built rarely and specifically to snipe enemy Carriers, but a
 * Scout under six shield points stops trading volleys entirely -
 * it runs from every enemy that can hit it until it is ten edge
 * tiles clear, then holds there (shields regen, no chasing back
 * into the fight while critical). Runs in Agent.execute below
 * Combat.tryDodge, beside the BeDetector/BeCorsair drivers;
 * healthy Scouts fall through to the intent/Fight chain (their
 * Dogfight micro against carriers is unchanged).
 */
object BeScout {

  /** Shield points below which the Scout stops attacking. */
  val criticalShields: Int = 6

  /** Separation the flee restores, in edge tiles. */
  val fleeRangeTiles: Double = 10.0

  /** Shield-critical read (pure points for the suite). */
  def shieldCritical(shieldPoints: Int): Boolean =
    shieldPoints < criticalShields

  /** Flee destination (pure pixels for the suite): on the ray FROM
    * the nearest foe THROUGH the hull, far enough that the edge gap
    * reaches the flee ring. The nearest foe alone sets the ray -
    * the old all-foes centroid could sit behind the Scout and
    * throw the flee straight into the nearest gun (review fix). */
  def fleeDest(nearestFoe: Pixel, own: Pixel, nearestTiles: Double): Pixel =
    nearestFoe.project(own, nearestFoe.pixelDistance(own) + (fleeRangeTiles - nearestTiles) * 32.0)

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Scout(unit) || ! unit.ready) return false

    if ( ! shieldCritical(unit.shieldPoints)) return false

    val foes = unit.matchups.enemies.view.filter(e =>
      e.alive && AliveEnemyTargets.isValidTargetFor(unit, e) && e.unitClass.canAttack(unit.unitClass)).toSeq
    if (foes.isEmpty) return false

    val nearest = foes.reduceOption((a, b) => if (unit.pixelDistanceEdge(a) <= unit.pixelDistanceEdge(b)) a else b).get
    val nearestTiles = unit.pixelDistanceEdge(nearest) * Maff.inv32
    unit.agent.act("BeScout")
    if (nearestTiles >= fleeRangeTiles) {
      Commander.hold(unit)

      return true
    }

    val dest = fleeDest(nearest.pixel, unit.pixel, nearestTiles).clamp(32)
    unit.agent.decision.set(dest)
    Commander.move(unit)

    true
  }
}
