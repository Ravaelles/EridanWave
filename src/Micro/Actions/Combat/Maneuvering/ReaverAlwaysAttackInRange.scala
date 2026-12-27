package Micro.Actions.Combat.Maneuvering

import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets

/**
 * Reaver fire-on-retreat override (owner order 2026-12-27, Crona
 * trace f19564: a loaded Reaver in Fallback/Retreat walked past
 * enemies in scarab range without firing): a Reaver with a ready
 * gun and scarabs aboard shoots the nearest hittable enemy inside
 * its wound-scaled band even while retreating - range 7.9 tiles
 * while the shields are mostly whole (shieldWound <= 30), 7.5
 * once more damaged. Rear hulls that cannot shoot back through
 * the fight donate every volley the retreat steps past them.
 * Wired in Fight.perform beside AlwaysAttackInRange (AvoidLurkers
 * still outranks it for unseen lurkers); ordinary duel machinery
 * owns every other frame.
 */
object ReaverAlwaysAttackInRange {

  /** Shield-wound line for the wider band, in missing shield points. */
  val healthyShieldWoundMax: Int = 30

  /** Fire band while shields are mostly whole, in edge tiles. */
  val healthyRangeTiles: Double = 7.9

  /** Fire band once more wounded, in edge tiles. */
  val woundedRangeTiles: Double = 7.5

  /** Wound-scaled fire band (pure numbers for the suite). */
  def attackRangeTiles(shieldWound: Int): Double =
    if (shieldWound <= healthyShieldWoundMax) healthyRangeTiles else woundedRangeTiles

  /** Fire gate (pure numbers for the suite): ready gun, scarabs
    * aboard, nearest hittable enemy strictly inside the band. */
  def applies(isReaver: Boolean, cooldownLeft: Int, scarabs: Int, shieldWound: Int, nearestEnemyTiles: Double): Boolean =
    isReaver && cooldownLeft == 0 && scarabs > 0 && nearestEnemyTiles < attackRangeTiles(shieldWound)

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Reaver(unit)) return false
    // Cheap gates before any scan (the leg runs per Fight frame).
    if (unit.cooldownLeft != 0 || unit.scarabs <= 0) return false

    val bandPx = attackRangeTiles(unit.shieldWound) * 32.0
    val candidates = unit.matchups.targets.view.filter(t =>
      AliveEnemyTargets.isValidTargetFor(unit, t) && unit.canAttack(t) &&
        unit.pixelDistanceEdge(t) < bandPx).toSeq
    if (candidates.isEmpty) return false

    NearestShot.pick(candidates, (t: UnitInfo) => unit.pixelDistanceEdge(t)).exists { pick =>
      // Register like the ladder does: take alone leaves a stale
      // agent.toAttack when already ordered onto this target.
      unit.agent.toAttack = Some(pick)
      NearestShot.take(unit, "ReaverAlwaysAttack", Seq(pick))
    }
  }
}
