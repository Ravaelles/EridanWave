package Micro.Actions.Combat.Decisioning.Combat.Kernels

/**
 * Abuse spacing (pure pixels for the suite): minimum space an
 * outranged hull keeps from the deepest threat. Warriors widen it,
 * targeted and faster closers widen it more, a range edge clamps it -
 * one home so the poke never drifts apart per leg.
 */
object AbuseSpacing {

  /** Base standoff, in pixels: never closer than this to begin with. */
  val basePixels: Double = 16.0

  /** Widening step, in pixels: one per warrior, targeted and faster band. */
  val widenPixels: Double = 32.0

  /** Target lead, in pixels: the cap sits this inside the gun's reach. */
  val targetLeadPixels: Double = 24.0

  /** Widening for one threat (pure pixels for the suite): warriors
    * widen the space, targeted and faster closers widen it more - only
    * warriors count, never workers or static guns. */
  def widenForWarrior(isWarriorThreat: Boolean, targetedByThreat: Boolean, foeFasterThanUs: Boolean, current: Double): Double = {
    var space = current
    if (isWarriorThreat) {
      space += widenPixels
      if (targetedByThreat) space += widenPixels
      if (foeFasterThanUs) space += widenPixels
    }

    space
  }

  /** Range clamp for one threat (pure pixels for the suite): a gun we
    * outrange caps the space at half the differential - standing
    * farther than that donates the shot we already own. */
  def clampForRange(canAttackThreat: Boolean, rangeDifferential: Double, current: Double): Double =
    if (canAttackThreat && rangeDifferential > 0) Math.min(current, rangeDifferential / 2) else current

  /** Target cap (pure pixels for the suite): a ready gun caps the space
    * inside its own reach minus the lead, so the poke never walks out
    * of a shot it could take standing. */
  def capForTarget(targetReady: Boolean, rangeOrMaxPx: Double, current: Double): Double =
    if (targetReady) Math.min(current, rangeOrMaxPx - targetLeadPixels) else current
}
