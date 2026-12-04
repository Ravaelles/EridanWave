package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Early hold (owner order, 1Drag_v_1Zeal): a committed chaser closing
 * head-on meets a planted gun instead of a walk-in - the duel holds
 * before the chaser arrives instead of marching out to meet it.
 * Latched so small waits never flap the frame: the hold stands
 * through the chase and releases only when the chaser stops or turns
 * away out of range. Keyed by unit, swept per game.
 *
 * Sits above the fresh holds on purpose: walking out to meet a run
 * donates the duel, so a committed chase outranks fresh shields and
 * fresh volleys alike. The victimless frames below keep their
 * stand-down (no victim, no hold - the rung checks it first), and the
 * contact bars above plus the race itself keep cooling contact out:
 * at contact the arrival is already here, so a cooling gun fails the
 * race and yields instead of holding. The mid-duel hold-shot below
 * owns contact frames; this owns the approach alone.
 */
object KiteEarlyHold {

  private val earlyHoldLatch = new Utilities.Latch

  def hold(f: KiteSituation): Option[KiteVerdict] = {
    // Victimless frames stand down as before: no victim, no hold -
    // the entry gate below owns them, never the chase.
    if ( ! f.hasVictim) return None

    if (earlyHoldVsVulture(f)) return Some(HoldShot)

    if (earlyHoldVsChaser(f)) return Some(HoldShot)

    None
  }

  /**
   * Early hold vs vultures (owner order): vultures keep their own
   * doctrine verbatim - the early hold never claims one, and a vulture
   * interlude clears the latched hold instead of bridging it into the
   * next duel. Same verdicts as yesterday, no drift on the fastest
   * chaser in the game.
   */
  private def earlyHoldVsVulture(f: KiteSituation): Boolean = {
    if ( ! f.isVultureChaser) return false

    earlyHoldLatch(f.unitId, fires = false, releases = true)

    false
  }

  /**
   * Early hold vs designated chaser (owner order, 1Drag_v_1Zeal): a
   * committed chaser closing head-on meets a planted gun instead of a
   * walk-in. Losing the chaser clears the hold outright - the next
   * duel re-earns it instead of inheriting a stale plant.
   */
  private def earlyHoldVsChaser(f: KiteSituation): Boolean = {
    if ( ! f.hasDesignatedChaser) {
      earlyHoldLatch(f.unitId, fires = false, releases = true)

      return false
    }

    if (f.isVultureChaser) return false

    // A blown margin clears the latch outright (owner order): no hold
    // meets a chase the duel already yields - the next duel re-earns
    // the hold instead of bridging the cooldown into contact.
    if (f.marginHold) {
      earlyHoldLatch(f.unitId, fires = false, releases = true)

      return false
    }

    val closing = f.chaserClosingPxPerFrame > 0
    earlyHoldLatch(
      f.unitId,
      fires = HoldToShoot.entersEarly(closing, f.chaserFacingUs, f.hasHittable) &&
        HoldToShoot.shouldStand(
          f.chaserGapPx,
          HoldToShoot.effectiveRange(f.chaserRangePx, f.chaserClosingPxPerFrame, windupFrames = 0, f.brakingGlidePx) +
            HoldToShoot.approachBonusPx(f.chaserClosingPxPerFrame, f.chaserTopSpeedPxPerFrame),
          f.cooldownLeft,
          f.latencyFrames,
          f.chaserClosingPxPerFrame,
          HoldToShoot.holdMarginFrames),
      releases = HoldToShoot.releasesEarly(f.hasHittable, closing, f.chaserFacingUs))
  }
}
