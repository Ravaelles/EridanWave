package Micro.Actions.Protoss

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.AirFlee
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import ProxyBwapi.UnitTracking.AliveEnemyTargets
import Utilities.Latch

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
 *
 * The critical read is LATCHED (review fix 2026-12-25): shields
 * regenerate past six within seconds of breaking contact, and
 * the stateless gate handed the hull straight back to Dogfight
 * at a whisper of shields - wounded Scouts visibly kept trading
 * volleys with carriers. Entry stays under six; release needs
 * thirty shields. Legs log their own names (ScoutFlee /
 * ScoutHoldRegen) so the vlog distinguishes running from holding.
 */
object BeScout {

  /** Shield points below which the Scout stops attacking. */
  val criticalShields: Int = 6

  /** Shield points at which a latched critical Scout rejoins. */
  val recoverShields: Int = 30

  /** Separation the flee restores, in edge tiles. */
  val fleeRangeTiles: Double = 10.0

  /** Shield-critical read (pure points for the suite). */
  def shieldCritical(shieldPoints: Int): Boolean =
    shieldPoints < criticalShields

  /** Recovery read (pure points for the suite): the latch release. */
  def shieldRecovered(shieldPoints: Int): Boolean =
    shieldPoints >= recoverShields

  private val criticalLatch = new Latch

  /** Critical latch (per-unit state): enters under six shields,
    * holds through partial regeneration, releases at thirty. */
  def criticalLatched(unitId: Int, shieldPoints: Int): Boolean =
    criticalLatch(unitId,
      fires = shieldCritical(shieldPoints),
      releases = shieldRecovered(shieldPoints),
      initial = shieldCritical(shieldPoints))

  def reset(): Unit = criticalLatch.reset()

  /** Flee destination (pure pixels for the suite): on the ray FROM
    * the nearest foe THROUGH the hull, far enough that the edge gap
    * reaches the flee ring. The nearest foe alone sets the ray -
    * the old all-foes centroid could sit behind the Scout and
    * throw the flee straight into the nearest gun (review fix). */
  def fleeDest(nearestFoe: Pixel, own: Pixel, nearestTiles: Double): Pixel =
    nearestFoe.project(own, nearestFoe.pixelDistance(own) + (fleeRangeTiles - nearestTiles) * 32.0)

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Scout(unit) || ! unit.ready) return false

    // Latch first (review fix): the critical state must track shield
    // regeneration even on foe-less frames, or partial regen would
    // release it the moment contact resumes.
    if ( ! criticalLatched(unit.id, unit.shieldPoints)) return false

    val foes = unit.matchups.enemies.view.filter(e =>
      e.alive && AliveEnemyTargets.isValidTargetFor(unit, e) && e.canAttack(unit)).toSeq
    if (foes.isEmpty) return false

    val nearest = foes.reduceOption((a, b) => if (unit.pixelDistanceEdge(a) <= unit.pixelDistanceEdge(b)) a else b).get
    val nearestTiles = unit.pixelDistanceEdge(nearest) * Maff.inv32
    if (nearestTiles >= fleeRangeTiles) {
      unit.agent.act("ScoutHoldRegen")
      Commander.hold(unit)

      return true
    }

    // Corner-guarded flee through the shared AirFlee mechanism
    // (review fix M19): same nearest-foe ray and ring distance as
    // fleeDest, slid out of map-corner trap squares. Zero center
    // distance to the foe never claims a move-to-self.
    if (unit.pixel.pixelDistance(nearest.pixel) <= 0) return false

    unit.agent.act("ScoutFlee")
    val dest = AirFlee.fleeScored(
      unit.pixel,
      Seq((nearest.pixel, -nearestTiles)),
      _ => true,
      (fleeRangeTiles - nearestTiles) * 32.0,
      With.mapPixelWidth,
      With.mapPixelHeight).getOrElse(fleeDest(nearest.pixel, unit.pixel, nearestTiles).clamp(32))
    unit.agent.decision.set(dest)
    Commander.move(unit)

    true
  }
}
