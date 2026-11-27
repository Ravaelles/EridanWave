package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Healthy reposition (owner order): a relatively healthy dragoon the
 * kite verdict catches slides at the gun's edge instead of yielding
 * ground - the gun cools either way, but the line keeps its range.
 * Wounded past the hull floor or loaded inside the volley window, the
 * old legs decide: this owns only cooling healthy hulls, never loaded
 * volleys and never dying ones. Pure numbers for the suite; the kite
 * behavior reads it where it would otherwise yield.
 */
object HealthyReposition {

  /** Kite only past this much shield damage - fresher hulls hold. */
  var repositionShieldWound: Int = 18

  /** ... while the hull still holds at least this much total HP. */
  var repositionHp: Int = 66

  /** ... and the gun still needs at least this many cooling frames. */
  var repositionCooldown: Int = 18

  /**
   * Slide instead of yield (pure numbers for the suite): a cooling,
   * scratched-but-healthy dragoon repositions at the edge instead of
   * kiting away. Loaded guns hold their volleys elsewhere, dying hulls
   * keep their flight, blades keep their own duel.
   */
  def slidesInsteadOfKiting(
    isDragoon: Boolean,
    shieldWound: Int,
    totalHp: Int,
    cooldownLeft: Int): Boolean =
    isDragoon &&
      shieldWound >= repositionShieldWound &&
      totalHp >= repositionHp &&
      cooldownLeft >= repositionCooldown
}
