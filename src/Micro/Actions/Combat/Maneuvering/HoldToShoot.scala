package Micro.Actions.Combat.Maneuvering

/**
 * Hold-to-shoot race (no game access), ported from
 * f/dropped-messy-2026 Kiting.HoldToShoot (Atlantis
 * ProtossAttackHoldToShoot lineage): the nominal range is not
 * the range at which a shot lands while both sides move. Orders
 * take latency frames, and the chaser keeps closing through all
 * of it. This answers the race: if the weapon is ready when the
 * enemy reaches effective range (own reach plus the chaser's
 * speed-capped approach lead, with a hold margin for
 * order-issue slop), stand and wait (no wasted ground); else
 * kite.
 *
 * Slot/vintage/override (rule 33): writes through Combat's
 * existing Reposition branch (the HoldShot plant replaces the
 * drift-back forces there only); computed per frame (live reads);
 * demotes only the Reposition drift - BeDragoonVsSlowlot margin
 * race, the Fallback potshot transition and
 * JudgmentModifiers.vultureHold are separate questions with
 * their own gates and are not overridden here.
 *
 * Head-on scope: the caller passes the closing speed along the
 * gap axis (a committed chaser runs it at ~full speed straight
 * at us). A runner (closing <= 0) never holds. Physics stays in
 * pixels inside; the seam converts once.
 *
 * Calibration warning (owner order 2026-12-27): over-braking is
 * the failure mode - plant too far out and the hull stops
 * outside reach and loses the shot entirely. Every term is
 * speed-relative by construction (the approach lead is capped
 * by the chaser's own top speed).
 */
object HoldToShoot {

  /** Extra frames of arrival lead required to stand (order-issue slop). */
  val holdMarginFrames: Int = 5

  /** Cooldown at or below which a Dragoon fires instead of kiting.
    * Owner order 2026-12-27 sets 4 (the old tree shipped 5; same
    * value as CrucialAirSnipe.dtCooldownFrames by coincidence of
    * "gun essentially ready", different questions - DT duel terms
    * vs vulture potshot readiness). */
  val attackCooldownFrames: Int = 4

  /** Head-on lead, in frames of chaser travel: a committed fast
    * chaser eats the shot early, so the plant trusts its speed - slow
    * zealots earn a fraction of the old flat reach. Shared by every
    * chaser kind; the speed carries the per-unit difference, upgrades
    * included (topSpeed already counts legs, boosters and thrusters).
    * Small on purpose: a few frames shaved for half a tile of safe
    * extra reach, never a plant that cannot shoot. */
  val approachLeadFrames: Double = 2.0

  /**
   * Approach bonus (pure pixels for the suite): frames of the
   * chaser's head-on closure, capped by what its unit type can
   * run (upgrade-aware top speed). A vulture at full sprint earns
   * 16px past our reach, a zealot 8, a stood or fleeing chaser
   * nothing - only the component that actually closes ever
   * counts, so a turn strands at most the two lead frames
   * instead of a blind plant.
   */
  def approachBonusPx(closingPxPerFrame: Double, chaserTopSpeedPxPerFrame: Double): Double =
    math.max(0.0, math.min(closingPxPerFrame, chaserTopSpeedPxPerFrame)) * approachLeadFrames

  /** Potshot reach past our own range that still draws fire, in tiles. */
  val potshotBonusTiles: Double = 1.5

  /**
   * Vulture potshot (pure numbers for the suite): with the gun
   * nearly ready and a Vulture closing head-on inside our reach
   * plus the bonus, shoot instead of picking another duel - the
   * shot is free, the kite is not. The caller feeds live gap,
   * reach, cooldown and facing; this only combines them.
   */
  def shouldPotshotVulture(
      distPx: Double,
      ownRangePx: Double,
      cooldownLeft: Int,
      foeFacingUs: Boolean): Boolean =
    foeFacingUs &&
      cooldownLeft <= attackCooldownFrames &&
      distPx <= ownRangePx + potshotBonusTiles * 32.0

  /**
   * Vulture duel (pure numbers for the suite): with the gun
   * nearly ready and a Vulture in range, shoot it instead of
   * yielding ground; a Vulture sprinting straight at us meets
   * the shot already past our reach, so the kite never donates
   * free distance. The caller feeds live gap, reach, cooldown,
   * closing speed, facing and the chaser's own top speed
   * (upgrade-aware); this only combines them.
   */
  def shouldStandVsVulture(
      distPx: Double,
      rangePx: Double,
      cooldownLeft: Int,
      latencyFrames: Int,
      closingPxPerFrame: Double,
      foeFacingUs: Boolean,
      chaserTopSpeedPxPerFrame: Double): Boolean = {
    if (distPx <= rangePx && cooldownLeft <= attackCooldownFrames) return true
    if ( ! foeFacingUs || closingPxPerFrame <= 0) return false

    shouldStand(
      distPx,
      rangePx + approachBonusPx(closingPxPerFrame, chaserTopSpeedPxPerFrame),
      cooldownLeft,
      latencyFrames,
      closingPxPerFrame,
      holdMarginFrames)
  }

  /**
   * True when the weapon is ready on enemy arrival: stand and
   * wait. Gap and range in pixels, times in frames.
   */
  def shouldStand(
      gapPx: Double,
      effectiveRangePx: Double,
      cooldownLeft: Int,
      latencyFrames: Int,
      closingPxPerFrame: Double,
      holdMarginFrames: Int): Boolean = {
    if (closingPxPerFrame <= 0) return false

    val reachIn = (gapPx - effectiveRangePx) / closingPxPerFrame
    val readyIn = cooldownLeft + latencyFrames

    // Already inside: the chaser is here, so a loaded gun holds
    // and a cooling one kites - latency delays the order, it
    // never unloads the gun, so it must not veto the hold.
    if (reachIn <= 0) return cooldownLeft <= 0

    reachIn >= readyIn + holdMarginFrames
  }
}
