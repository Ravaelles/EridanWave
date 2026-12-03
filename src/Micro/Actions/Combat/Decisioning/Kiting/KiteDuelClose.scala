package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Duel close (owner order): melee pressing a ranged hull inside our
 * reach means distance is life - unless the hull is dying (it spends
 * first), fresh (the wound ladder owns it), or healthy against nothing
 * that reaches (it holds). Total function: a declined press falls
 * through to the wound ladder, a declined ladder to the hold shot,
 * masonry, and finally the shared yield.
 */
object KiteDuelClose {

  /**
   * Early-hold latch (owner order, 1Drag_v_1Zeal): a committed chaser
   * closing head-on meets a planted gun instead of a walk-in - the
   * duel holds before the chaser arrives instead of marching out to
   * meet it. Latched so small waits never flap the frame: the hold
   * stands through the chase and releases only when the chaser stops
   * or turns away out of range. Keyed by unit, swept per game.
   */
  private val earlyHoldLatch = new Utilities.Latch

  def duel(dragoon: DragoonDuel, zealot: ZealotDuel, zergRules: Boolean, pvpRules: Boolean, terranPure: Boolean, f: KiteSituation): Option[KiteVerdict] = {
    if (earlyHoldVsVulture(f)) return Some(HoldShot)

    if (earlyHoldVsChaser(f)) return Some(HoldShot)

    val cooling = ! dragoon.holdsForVolley(f.cooldownLeft)
    val coolingEarly = KiteEngine.pressesEarly(zergRules, cooling, f.meleeChase)
    val hydraPress = f.isDragoon &&
      KiteEngine.fleesHydras(zergRules, f.shieldPoints, f.cooldownLeft, f.hydraClosing)
    val terranPress = f.isDragoon &&
      KiteEngine.pressesTerran(terranPure, cooling, f.gunsNear)
    val pvzKite = f.isDragoon && zergRules &&
      KiteEngine.kitesZergDuel(f.shieldWound, f.meleeWithin2Tiles)
    val pressExempt = pvzKite || (f.isDragoon && (coolingEarly || terranPress)) || hydraPress
    val shielded = f.maxShields > 0
    // Kite while cooling: melee pressing a ranged hull inside our reach means distance is life.
    val meleeNear = f.meleeNearMargin
    val meleePressing = ! f.isMelee && (meleeNear || (! f.gunsNear && f.meleeChase) || coolingEarly || hydraPress || terranPress)
    val zergFresh = zergRules && shielded && f.shieldWound <= dragoon.zergShieldWound && ! pressExempt
    if ((pvpRules || zergRules || terranPure) && ! zergFresh && meleePressing &&
      ! dragoon.isNearDead(f.shieldPoints, f.maxShields) &&
      ! (zergRules && KiteEngine.holdsHealthyGround(f.fullyHealthy, f.meleeContactHold))) {
      val edge = dragoon.holdsTheEdge(f.nearestMeleeTiles, f.edgeTiles)
      val loadedVolley = dragoon.holdsForVolley(f.cooldownLeft)
      val fastestBlade = f.fastestBladeSpeed
      val hasHittable = f.hasHittable
      if (hasHittable && dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) && dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, edge) && ((edge && (f.gunsNear || loadedVolley)) || (f.gunsNear && loadedVolley) ||
        (loadedVolley && KiteEngine.shouldTradeContact(f.unitTopSpeed, fastestBlade)))) return Some(HoldVolley)

      return Some(Kite(packMeleeNearby = f.hasMeleeNearby))
    }

    if ( ! shouldKite(f, dragoon, zealot, pressExempt, zergRules, pvpRules)) return Some(StandDown)
    // Bleeding hulls never hold-to-shoot into blades.
    if (dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) && dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, dragoon.holdsTheEdge(f.nearestMeleeTiles, f.edgeTiles)) && holdingShot(f, dragoon)) return Some(HoldShot)
    // Masonry never chases: a building anchor holds instead of yielding.
    if (KiteEngine.holdAgainstBuildings(f.anchorIsBuilding)) return Some(StandDown)

    Some(Kite(packMeleeNearby = f.hasMeleeNearby))
  }

  private def shouldKite(f: KiteSituation, dragoon: DragoonDuel, zealot: ZealotDuel, pressExempt: Boolean, zergRules: Boolean, pvpRules: Boolean): Boolean = {
    if (f.isMelee) return shouldKiteMelee(f, zealot, zergRules, pvpRules)
    // Healthy hulls with nothing close hold the line.
    if (f.maxShields > 0 && f.shieldWound == 0 && f.clearWithin2Tiles) return false
    // Zerg fresh hulls hold: the classic ladder owns the rest.
    if (zergRules && f.maxShields > 0 && f.shieldWound <= dragoon.zergShieldWound && ! KiteEngine.kitesZergDuel(f.shieldWound, f.meleeWithin2Tiles)) return false
    // Fresh PvP hulls hold their loaded volleys, contact or not.
    if (pvpRules && f.maxShields > 0) {
      if ( ! dragoon.shouldKite(f.shieldWound, f.contactCloseKite) && dragoon.holdsForVolley(f.cooldownLeft)) return false
    }
    // Near-dead hulls kite on melee contact alone.
    if (dragoon.shouldFleeNearDead(f.shieldPoints, f.maxShields, f.enemyInMargin, f.hasMeleeNearby)) return true
    // PvP cooling allowance: 18+ frames of wait with the enemy pressing.
    if (dragoon.kitesWhileCooling(pvpRules, f.cooldownLeft, f.enemyInMargin)) return true
    if ( ! dragoon.shouldRetreatRanged(f.totalHealth, f.cooldownLeft, f.enemyInMargin, f.hasMeleeNearby)) return false

    true
  }

  private def shouldKiteMelee(f: KiteSituation, zealot: ZealotDuel, zergRules: Boolean, pvpRules: Boolean): Boolean = {
    if (zergRules && f.maxShields > 0 && f.shieldWound <= zealot.zergShieldWound) return false

    val foeIsLing = f.foeSlowLingInMargin || f.foeSpeedLingInMargin
    if ( ! MaintainRangeFromYourTarget.mayYield(
      MaintainRangeFromYourTarget.stance(isDragoon = false, foeIsLing))) return false
    if (pvpRules) {
      if (zealot.holdsWhenCalm(f.framesSinceDamage, f.totalHealth)) return false

      if (KiteEngine.standsWithWeakerPack(f.zealotPackHpTotal, f.zealotPackCount, f.totalHealth)) return false
    }

    zealot.shouldRetreatMelee(
      totalHp = f.totalHealth,
      coolingDown = f.cooldownLeft > 0,
      hasSlowLingNearby = f.foeSlowLingInMargin,
      hasSpeedlingNearby = f.foeSpeedLingInMargin,
      packIntact = f.packIntact,
      outnumberedByZealots = f.foeZealotsInMargin > f.matesInMargin + 1,
      attackingMelee = f.attackingMelee)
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

  private def holdingShot(f: KiteSituation, dragoon: DragoonDuel): Boolean = {
    if ( ! f.hasDesignatedChaser) return false

    if (f.isVultureChaser) vsVultureHold(f) else vsChaserHold(f, dragoon)
  }

  private def vsVultureHold(f: KiteSituation): Boolean = {
    HoldToShoot.shouldStandVsVulture(
      f.chaserGapPx,
      f.ownRangeVsChaserPx,
      f.cooldownLeft,
      f.latencyFrames,
      f.chaserClosingPxPerFrame,
      f.chaserFacingUs,
      f.chaserTopSpeedPxPerFrame)
  }

  private def vsChaserHold(f: KiteSituation, dragoon: DragoonDuel): Boolean = {
    HoldToShoot.shouldStand(
      f.chaserGapPx,
      HoldToShoot.effectiveRange(f.chaserRangePx, f.chaserClosingPxPerFrame, windupFrames = 0, f.brakingGlidePx) +
        HoldToShoot.approachBonusPx(f.chaserClosingPxPerFrame, f.chaserTopSpeedPxPerFrame),
      f.cooldownLeft,
      f.latencyFrames,
      f.chaserClosingPxPerFrame,
      HoldToShoot.holdMarginFrames)
  }
}
