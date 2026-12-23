package Micro.Targeting

/**
 * Pure Overlord snipe rule (no game access): Overlords die only when there
 * is nothing better to shoot. Chasing a fleeing Overlord across the map
 * while its friends chew the army is the classic way to split a winning
 * fight in half, so an Overlord is a legal target only inside our firing
 * range with no hittable combat enemy within eight tiles. Lone
 * Overlords still die. (Ported from f/step-a, widened from their
 * in-range-only alternative count to the owner's 8-tile rule.)
 */
object OverlordSnipe {

  /** Enemy combat presence that suppresses Overlord shots, in edge tiles. */
  val combatNearTiles: Double = 8.0

  def allowed(overlordInRange: Boolean, combatNear: Boolean): Boolean =
    overlordInRange && ! combatNear

  /** Suppressor range check (pure kernel for the suite): box-edge
    * distance inside the suppressor radius, boundary inclusive. */
  def withinSuppressorTiles(distPx: Double): Boolean =
    distPx <= combatNearTiles * 32.0
}
