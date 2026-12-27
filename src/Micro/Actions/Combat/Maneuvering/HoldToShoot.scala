package Micro.Actions.Combat.Maneuvering

/**
 * Hold-to-shoot race kernels (ported from f/dropped-messy-2026
 * Kiting.HoldToShoot, Atlantis ProtossAttackHoldToShoot lineage):
 * the nominal range is not the range at which a shot lands while
 * both sides move. Only the vulture potshot kernel lives here so
 * far - the full race (effectiveRange/shouldStand/early-hold) has
 * no consumer in this tree yet and lands with its kite duel.
 */
object HoldToShoot {

  /** Cooldown at or below which a Dragoon fires instead of kiting.
    * Owner order 2026-12-27 sets 4 (the old tree shipped 5). */
  val attackCooldownFrames: Int = 4

  /** Potshot reach past our own range that still draws fire, in tiles. */
  val potshotBonusTiles: Double = 1.5

  /**
   * Vulture potshot (pure numbers for the suite): with the gun nearly
   * ready and a Vulture closing head-on inside our reach plus the
   * bonus, shoot instead of picking another duel - the shot is free,
   * the kite is not. The caller feeds live gap, reach, cooldown and
   * facing; this only combines them.
   */
  def shouldPotshotVulture(
      distPx: Double,
      ownRangePx: Double,
      cooldownLeft: Int,
      foeFacingUs: Boolean): Boolean =
    foeFacingUs &&
      cooldownLeft <= attackCooldownFrames &&
      distPx <= ownRangePx + potshotBonusTiles * 32.0
}
