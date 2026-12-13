package Micro.Actions.Protoss.ReaverShuttle

/**
 * Loaded-volley ownership (pure numbers, owner order): a Reaver whose
 * gun is loaded (scarabs aboard, none in flight, cooldown ready) with
 * a hittable non-masonry victim attacks instead of walking - the pack
 * anchor, the cooling walk and the ride home never outrank a volley
 * that is ready now. Statics keep their own game (launch band,
 * back-off, hold cadence); this is the open-field duel only.
 */
object ReaverVolley {

  def mustShoot(scarabs: Int, hasActiveScarab: Boolean, cooldownLeft: Int, hasHittableNonStatic: Boolean): Boolean =
    scarabs > 0 && ! hasActiveScarab && cooldownLeft <= 0 && hasHittableNonStatic
}
