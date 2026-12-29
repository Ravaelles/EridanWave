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
 * their own gates and are not overridden here. The v2 kernels
 * below (shouldStandRace / aimRangePx, owner order 2026-12-27)
 * extend the same slots with both velocity components; the
 * Slowlot plant claim mirrors the race in that brain (it owns
 * the early-PvP zealot frames). Braking-model honesty (review
 * Major 3): shouldStandRace assumes the hull brakes to a stop
 * over brakingFrames - the Combat execution instead drifts to
 * its perch with urgency-scaled force, so the kernel is the
 * conservative bound the A/B validated, not a literal model of
 * the shipped movement; the Slowlot rendezvous tracks instead.
 *
 * Head-on scope: the caller passes the closing speed along the
 * gap axis (a committed chaser runs it at ~full speed straight
 * at us). A runner (closing < 0) never holds; a stationary
 * target already inside effective range plants and trades
 * (2026-12-28 mirror-duel fix). Physics stays in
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

  /** Frames our hull keeps its velocity while braking to a plant
    * (v2 race): the gap keeps closing through them. Tuned at 4
    * (iter1 A/B kept it; iter2's 2 with the potshot inside branch
    * over-held in packs and lost the 3Zeal flip - reverted). */
  val brakingFrames: Int = 4

  /** Minimum head-on alignment (cosine of enemy velocity to the gap
    * axis) for a closer to count as committed to our position: a
    * sideways passer must never plant us (v2 race and potshot). */
  val alignmentCosMin: Double = 0.5

  /** Velocity deadband, in px/frame: `speedApproaching` is
    * instantaneous - a hull turning or standing to fire reads
    * ~0 and must not flap the closing gates (owner order
    * 2026-12-27). One home for the band every seam shares. */
  val closingDeadbandPxPerFrame: Double = 0.25

  /** Closing speed after the deadband (pure pixels for the suite,
    * branch review 2026-12-28): inside the band the enemy counts
    * as stationary (0 - the plant race then judges by
    * gap/cooldown alone); beyond it the deadband subtracts. A
    * FLEEING approach (raw < -band) stays negative on purpose:
    * the race kernels veto runners with `approach < 0`, and the
    * old seam clamp `max(0, raw - band)` mapped fleeing to 0,
    * silently defeating that veto in the v1 path (the v2
    * alignment gate covered it by construction). */
  def closingAfterDeadband(approachRawPxPerFrame: Double): Double =
    if (approachRawPxPerFrame < -closingDeadbandPxPerFrame) approachRawPxPerFrame
    else math.max(0.0, approachRawPxPerFrame - closingDeadbandPxPerFrame)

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
   * reach, cooldown and facing; this only combines them. Inside
   * our own reach facing no longer gates (owner order
   * 2026-12-29): an orbiting vulture never reads as closing.
   */
  def shouldPotshotVulture(
      distPx: Double,
      ownRangePx: Double,
      cooldownLeft: Int,
      foeFacingUs: Boolean): Boolean =
    // Facing gates only the bonus-reach shot (closing from
    // outside): already inside our reach the gun fires whatever
    // the vulture's heading - an orbiting vulture at <1 tile
    // reads ~0 approach speed forever and must not starve the
    // shot (owner order 2026-12-29, Iron Bot trace f11435+).
    (foeFacingUs || distPx <= ownRangePx) &&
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
    // Stationary target already inside effective range (owner
    // order 2026-12-28, 1Drag_v_1Drag trace: vs a planted equal
    // dragoon the old closing<=0 veto sent us into
    // Approach/Reposition churn - stepping back during cooldown
    // only donated volleys): plant and trade in place. A fleeing
    // target (closing < 0) still never plants.
    if (closingPxPerFrame < 0) return false
    if (closingPxPerFrame == 0) return gapPx <= effectiveRangePx

    val reachIn = (gapPx - effectiveRangePx) / closingPxPerFrame
    val readyIn = cooldownLeft + latencyFrames

    // Already inside: the chaser is here, so a loaded gun holds
    // and a cooling one kites - latency delays the order, it
    // never unloads the gun, so it must not veto the hold.
    if (reachIn <= 0) return cooldownLeft <= 0

    reachIn >= readyIn + holdMarginFrames
  }

  /**
   * Head-on alignment (v2): the enemy's closing component along
   * the gap axis against its full speed. A committed chaser runs
   * this at ~1; a sideways passer at ~0. A stationary enemy
   * (speed zero) counts as aligned: it is not passing sideways,
   * it is THERE - the plant race then judges by gap/cooldown
   * alone (2026-12-28 mirror-duel fix).
   */
  def alignedApproach(enemyApproachPxPerFrame: Double, enemySpeedPxPerFrame: Double): Boolean =
    enemySpeedPxPerFrame == 0 || enemyApproachPxPerFrame >= alignmentCosMin * enemySpeedPxPerFrame

  /**
   * Rendezvous aim range (pure pixels, owner calibration
   * 2026-12-27): weapon range plus aimFrames of enemy closure.
   * Positive aims outside weapon range (stop farther out, wait
   * for entry); negative sits inside range (wait for the gun).
   * The shipped default is -1 (sweep-pinned, see Combat gate).
   */
  def aimRangePx(ownRangePx: Double, closingPxPerFrame: Double, aimFrames: Double): Double =
    math.max(0.0, ownRangePx + math.max(0.0, closingPxPerFrame) * aimFrames)

  /**
   * Edge allowance -> center distance (pure pixels for the suite;
   * review fix Major 2): weapon allowances are EDGE distances, but
   * the rendezvous point is projected center-to-center - the
   * half-dims sum bridges the two (the Slowlot seam then takes one
   * exact box-distance correction step). Without this the firing
   * point sat ~1 tile inside the intended stance and the aim knob
   * silently tuned around the offset for one hull pairing only.
   */
  def rendezvousCenterPx(edgeAllowancePx: Double, ownDimMax: Int, foeDimMax: Int): Double =
    edgeAllowancePx + (ownDimMax + foeDimMax) / 2.0

  /**
   * Rendezvous reachability (pure numbers for the suite): the hull
   * cannot move during order latency, so the movement horizon is
   * the cooldown itself (with lateness floored at the latency for
   * an already-ready gun, where moving now is still the play).
   */
  def rendezvousReachable(distPx: Double, topSpeedPxPerFrame: Double, cooldownLeft: Int, latencyFrames: Int): Boolean =
    distPx <= topSpeedPxPerFrame * math.max(cooldownLeft, latencyFrames)

  /** Multi-threat plant veto (pure booleans for the suite; review
    * fix Major 4): a plant judges EVERY approaching threat, not
    * just the nearest - one passing race beside a second closer
    * whose race fails must not plant. */
  def plantClears(races: Seq[Boolean]): Boolean =
    races.nonEmpty && races.forall(identity)

  /**
   * Vector hold race (v2, pure numbers): both velocity components
   * along the gap axis. Planting stops us over brakingFrames
   * (our signed component decays linearly, average half); after
   * the stop the enemy closes at its approach component. Stand
   * when the gun is ready (cooldown + latency + margin) before
   * the enemy reaches effective range. Arrival during braking
   * needs a loaded gun, exactly like shouldStand's inside branch.
   */
  def shouldStandRace(
      gapPx: Double,
      effectiveRangePx: Double,
      cooldownLeft: Int,
      latencyFrames: Int,
      enemyApproachPxPerFrame: Double,
      ourTowardEnemyPxPerFrame: Double,
      brakingFrames: Int,
      holdMarginFrames: Int): Boolean = {
    val shrinkDuringBraking =
      enemyApproachPxPerFrame * brakingFrames + ourTowardEnemyPxPerFrame * brakingFrames / 2.0
    val gapAfterBraking = gapPx - shrinkDuringBraking
    // Stationary target (review fix, mirror of shouldStand):
    // already inside effective range after braking - plant and
    // trade in place instead of churn. Fleeing never plants.
    if (enemyApproachPxPerFrame < 0) return false
    if (enemyApproachPxPerFrame == 0) return gapAfterBraking <= effectiveRangePx
    // Already inside: the chaser is here, so a loaded gun holds
    // and a cooling one kites (same contract as shouldStand).
    if (gapAfterBraking <= effectiveRangePx) return cooldownLeft <= 0

    val reachIn = brakingFrames + (gapAfterBraking - effectiveRangePx) / enemyApproachPxPerFrame
    val readyIn = cooldownLeft + latencyFrames

    reachIn >= readyIn + holdMarginFrames
  }
}
