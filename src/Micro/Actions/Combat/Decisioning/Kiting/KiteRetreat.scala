package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Retreat verdicts (owner order): when the hull saves itself - ranged
 * retreats, contact flight, near-dead flight, lone-gun caution, hydra
 * flight, melee retreats, calm holds, pack stands. Pure flags in, no
 * game reads; split from KiteEngine so the retreat question has one home.
 */
object KiteRetreat {
  val loneGunCooldownFrames: Int = 6
  val loneGunShieldWound: Int = 18

  /** Lone-gun radius, in tiles: no friendly blade this close means the
    * guns fight alone. */
  val loneGunZealotTiles: Double = 5.0
  /**
   * Lone-gun kite (pure flags for the suite): a PvP dragoon past its
   * cooldown with scratched shields and no friendly zealots around
   * always yields - the pack cannot afford the even trade alone.
   */
  def kitesLoneGun(pvpDuel: Boolean, cooldownLeft: Int, shieldWound: Int, noFriendlyZealots: Boolean): Boolean =
    pvpDuel && cooldownLeft >= loneGunCooldownFrames && shieldWound >= loneGunShieldWound && noFriendlyZealots
  /** Hydra press (owner order, ZealDrag_v_LingsHydra): a wounded PvZ
   * dragoon yields to hydras closing inside the chase band instead of
   * trading the whole cooldown standing - shields at forty or less with
   * the gun still nine-plus frames from firing. Whole hulls hold their
   * volleys, loaded guns spend them first, mirrors never see this. */
  val hydraFleeShields: Int = 40
  val hydraFleeCooldown: Int = 9
  def fleesHydras(pvzDuel: Boolean, shieldPoints: Int, cooldownLeft: Int, hydraClosing: Boolean): Boolean =
    pvzDuel && shieldPoints <= hydraFleeShields && cooldownLeft >= hydraFleeCooldown && hydraClosing
  def shouldRetreatRanged(
    profile: DragoonDuel,
    totalHealth: Int,
    cooldownLeft: Int,
    enemyInMargin: Boolean,
    hasMeleeNearby: Boolean): Boolean = {
    if ( ! enemyInMargin) return false
    // Melee on top of us always kites while cooling: standing trades
    // volleys for contact we cannot win, so the wound ladder is skipped.
    if (hasMeleeNearby) return cooldownLeft > profile.mildCooldown
    // Against ranged guns only the dying yield: the line holds its
    // volleys until the hull is nearly gone, then it saves itself.
    if (KiteWounds.isCriticallyWounded(profile, totalHealth)) return cooldownLeft > profile.criticalCooldown
    if (totalHealth < profile.kiteVsRangedHp) return cooldownLeft > profile.loadedCooldownFrames

    false
  }
  /** Absolute contact rule: a cooling, bleeding dragoon with blades on top always yields. */
  def mustFleeContact(profile: DragoonDuel, cooldownLeft: Int, meleeContact: Boolean, totalHealth: Int): Boolean =
    meleeContact && cooldownLeft >= profile.contactCooldownFrames && totalHealth < profile.contactHp
  def mustHideFromTemplar(profile: DragoonDuel, cooldownLeft: Int, templarNear: Boolean): Boolean =
    templarNear && cooldownLeft >= profile.imminentVolleyFrames

  // Near-dead and plant discipline.
  def shouldFleeNearDead(profile: DragoonDuel, shieldPoints: Int, maxShields: Int, enemyInMargin: Boolean, hasMeleeNearby: Boolean): Boolean =
    enemyInMargin && hasMeleeNearby && KiteWounds.isNearDead(profile, shieldPoints, maxShields)
  def fleesFirst(profile: DragoonDuel, totalHealth: Int, nearestMeleeTiles: Double): Boolean =
    KiteWounds.isSeriouslyWounded(profile, totalHealth) && nearestMeleeTiles <= profile.chaseTiles
  def holdsMeleeGround(profile: ZealotDuel, totalHealth: Int, cooldownLeft: Int): Boolean =
    totalHealth > profile.bladeHoldHp || cooldownLeft <= profile.bladeHoldCooldown
  def shouldRetreatMelee(
    profile: ZealotDuel,
    totalHp: Int,
    coolingDown: Boolean,
    hasSlowLingNearby: Boolean,
    hasSpeedlingNearby: Boolean,
    packIntact: Boolean,
    outnumberedByZealots: Boolean,
    attackingMelee: Boolean): Boolean =
    coolingDown && (
      hasSlowLingNearby ||
        (hasSpeedlingNearby && packIntact) ||
        outnumberedByZealots ||
        (totalHp <= profile.woundHp && attackingMelee))
  def holdsWhenCalm(profile: ZealotDuel, framesSinceDamage: Int, totalHp: Int): Boolean =
    framesSinceDamage > profile.calmFrames && totalHp > profile.calmHp
  def standsWithWeakerPack(mateHpTotal: Int, mateCount: Int, myHp: Int): Boolean =
    mateCount > 0 && mateHpTotal.toDouble / mateCount < myHp
  def holdsForPack(profile: KiteProfile, isMelee: Boolean, hasPack: Boolean, nearestMateTiles: Double, nearestFoeTiles: Double): Boolean =
    isMelee && hasPack && nearestMateTiles > profile.packBandTiles && nearestFoeTiles <= profile.chaseTiles
  /** Blades need no formation to yield: melee never holds formation slots. */
  def requiresFormation(melee: Boolean): Boolean = ! melee

  /** Formation gate (owner order, 2Drag_v_3Zeal): a ranged hull kites on
    * a dress line - without a slot there is nothing to dress, so the
    * march owns the frame. Post-holders keep their post and unpressed
    * hulls keep marching to the line either way. But a pressed hull
    * with no slot duels anyway: standing in the press without legs
    * donates it exactly like the lone hull the exemption was built
    * for - contact owns the feet, formation or not.
    */
  def holdsForFormation(melee: Boolean, engaged: Boolean, hasMates: Boolean, holdsPost: Boolean, pressed: Boolean): Boolean =
    requiresFormation(melee) && ! engaged && hasMates && (holdsPost || ! pressed)
}
