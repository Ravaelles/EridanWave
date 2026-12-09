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

  def duel(dragoon: DragoonDuel, zealot: ZealotDuel, zergRules: Boolean, pvpRules: Boolean, terranPure: Boolean, f: KiteSituation): Option[KiteVerdict] = {
    val cooling = ! dragoon.holdsForVolley(f.cooldownLeft)
    val coolingEarly = KitePress.pressesEarly(zergRules, cooling, f.meleeChase)
    val hydraPress = f.isDragoon &&
      KiteRetreat.fleesHydras(zergRules, f.shieldPoints, f.cooldownLeft, f.hydraClosing)
    val terranPress = f.isDragoon &&
      KitePress.pressesTerran(terranPure, cooling, f.gunsNear)
    val pvzKite = f.isDragoon && zergRules &&
      KitePress.kitesZergDuel(f.shieldWound, f.meleeWithin2Tiles)
    val pressExempt = pvzKite || (f.isDragoon && (coolingEarly || terranPress)) || hydraPress
    // Overwhelming stand (owner order, Drag_v_LingsUpg): full shields
    // with triple local eval trade instead of kiting - the pack
    // outguns the press, so the duel stands down and the volley legs
    // spend instead of yielding ground to a cleanup.
    if (f.isDragoon && zergRules && KitePress.standsOverwhelmingLings(f.shieldWound, f.localSkimRatio))
      return Some(StandDown)

    val shielded = f.maxShields > 0
    // Kite while cooling: melee pressing a ranged hull inside our reach means distance is life.
    val meleeNear = f.meleeNearMargin
    val meleePressing = ! f.isMelee && (meleeNear || (! f.gunsNear && f.meleeChase) || coolingEarly || hydraPress || terranPress)
    val zergFresh = zergRules && shielded && f.shieldWound <= dragoon.zergShieldWound && ! pressExempt
    if ((pvpRules || zergRules || terranPure) && ! zergFresh && meleePressing &&
      ! dragoon.isNearDead(f.shieldPoints, f.maxShields) &&
      ! (zergRules && KiteVolley.holdsHealthyGround(f.fullyHealthy, f.meleeContactHold))) {
      val edge = dragoon.holdsTheEdge(f.nearestMeleeTiles, f.edgeTiles)
      val loadedVolley = dragoon.holdsForVolley(f.cooldownLeft)
      val fastestBlade = f.fastestBladeSpeed
      val hasHittable = f.hasHittable
      if (hasHittable && ! f.marginHold && dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) && dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, edge) && ((edge && (f.gunsNear || loadedVolley)) || (f.gunsNear && loadedVolley) ||
        (loadedVolley && KiteEscape.shouldTradeContact(f.unitTopSpeed, fastestBlade)))) return Some(HoldVolley)

      return Some(Kite(packMeleeNearby = f.hasMeleeNearby))
    }

    if ( ! shouldKite(f, dragoon, zealot, pressExempt, zergRules, pvpRules)) return Some(StandDown)
    // Bleeding hulls never hold-to-shoot into blades. Blown slowlot
    // margins never hold either (owner order): the free shot costs a
    // swing, so the kite owns it until the blade is past the release.
    if ( ! f.marginHold && dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) && dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, dragoon.holdsTheEdge(f.nearestMeleeTiles, f.edgeTiles)) && holdingShot(f)) return Some(HoldShot)
    // Masonry never chases: a building anchor holds instead of yielding.
    if (KiteVolley.holdAgainstBuildings(f.anchorIsBuilding)) return Some(StandDown)

    Some(Kite(packMeleeNearby = f.hasMeleeNearby))
  }

  private def shouldKite(f: KiteSituation, dragoon: DragoonDuel, zealot: ZealotDuel, pressExempt: Boolean, zergRules: Boolean, pvpRules: Boolean): Boolean = {
    if (f.isMelee) return shouldKiteMelee(f, zealot, zergRules, pvpRules)
    // Healthy hulls with nothing close hold the line.
    if (f.maxShields > 0 && f.shieldWound == 0 && f.clearWithin2Tiles) return false
    // Zerg fresh hulls hold: the classic ladder owns the rest.
    if (zergRules && f.maxShields > 0 && f.shieldWound <= dragoon.zergShieldWound && ! KitePress.kitesZergDuel(f.shieldWound, f.meleeWithin2Tiles)) return false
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
    // Squad kite order (owner order, 10Zeal_v_Lings): the pack clock
    // fires every blade at once - a forced step-off owns this frame
    // outright instead of re-deriving the duel per hull. Fresh-hold,
    // dress and pack rules below stay for unforced frames; the bus
    // only ever orders UMS zealot packs against lings.
    if (f.squadKiteOrdered) return true

    if (zergRules && f.maxShields > 0 && f.shieldWound <= zealot.zergShieldWound) return false

    val foeIsLing = f.foeSlowLingInMargin || f.foeSpeedLingInMargin
    if ( ! MaintainRangeFromYourTarget.mayYield(
      MaintainRangeFromYourTarget.stance(isDragoon = false, foeIsLing))) return false
    if (pvpRules) {
      if (zealot.holdsWhenCalm(f.framesSinceDamage, f.totalHealth)) return false

      if (KiteRetreat.standsWithWeakerPack(f.zealotPackHpTotal, f.zealotPackCount, f.totalHealth)) return false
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

  private def holdingShot(f: KiteSituation): Boolean = {
    if ( ! f.hasDesignatedChaser) return false

    if (f.isVultureChaser) vsVultureHold(f) else vsChaserHold(f)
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

  private def vsChaserHold(f: KiteSituation): Boolean = {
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
