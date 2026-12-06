package Micro.Actions.Combat.Decisioning.Kiting

import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Combat.Maneuvering.IsReasonablePositionToRun
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass

/**
 * Kite engine (owner order: compose, never reimplement): every pure
 * kite verdict in one place, each reading a KiteProfile. Specialists
 * (dragoons vs zealots, vs dragoons, vs mixed, blades vs swarm) are
 * data in KiteProfiles, never new branches - the behavior picks a
 * profile per duel and every call below answers off it. Bodies moved
 * verbatim from the old per-duel objects; only the knob reads changed
 * to profile fields (unified where the audit found one number under
 * two names).
 */
object KiteEngine {

  // Wound ladder.

  /** Mirror-blade floor, in total HP (owner order, 4+3Zeal): a PvP
   * zealot at or above this never kites - kiting a mirror blade
   * donates the trade while the chaser swings for free, only dying
   * blades yield. */
  val mirrorBladeNoKiteHp: Int = 50

  /** Mirror hold (pure flags for the suite): a healthy PvP blade
   * stands and brawls instead of yielding. Non-mirrors keep today's
   * legs: ling surrounds still need the yield. */
  def holdsMirrorGround(isZealot: Boolean, foeProtoss: Boolean, totalHp: Int): Boolean =
    isZealot && foeProtoss && totalHp >= mirrorBladeNoKiteHp

  def isSeriouslyWounded(profile: KiteProfile, totalHealth: Int): Boolean =
    totalHealth <= profile.seriousWoundHp

  def isCriticallyWounded(profile: KiteProfile, totalHealth: Int): Boolean =
    totalHealth <= profile.criticalWoundHp

  /** A fully wounded unit sits this far (tiles) behind its line slot. Applied linearly with injury. */
  def woundOffsetTiles(profile: KiteProfile, injury01: Double): Double =
    Maff.clamp(injury01, 0.0, 1.0) * profile.maxOffsetTiles

  // Loaded volleys.

  def holdsForVolley(profile: DragoonDuel, cooldownLeft: Int): Boolean =
    cooldownLeft <= profile.loadedCooldownFrames

  def holdsTheEdge(profile: KiteProfile, distTiles: Double, rangeTiles: Double): Boolean =
    distTiles >= rangeTiles - profile.kiteEdgeTiles

  def holdsFire(profile: DragoonDuel, cooldownLeft: Int, hitPoints: Int, enemyClose: Boolean): Boolean =
    cooldownLeft <= profile.contactCooldownFrames && hitPoints >= profile.sturdyHullHp && ! enemyClose

  def holdsVolley(profile: DragoonDuel, cooldownLeft: Int, totalHealth: Int): Boolean =
    cooldownLeft >= profile.volleyHoldCooldown && totalHealth > profile.sturdyHullHp

  // Kite gates.

  def shouldKite(profile: DragoonDuel, shieldWound: Int, meleeNearby: Boolean): Boolean =
    shieldWound > profile.freshShieldWound && meleeNearby

  /** PvZ dragoon rule (owner order): the swarm always draws the kite -
   * only a fully healthy hull with no melee inside two tiles holds the
   * line. The mirror holds were tuned for dragoon mirrors, never for
   * lings on top. */
  def kitesZergDuel(shieldWound: Int, meleeWithin2Tiles: Boolean): Boolean =
    shieldWound > 0 || meleeWithin2Tiles

  /** Escape clearance (owner order): a dying hull wedged in its own pack
   * cannot slip out - mates stacked inside half a tile make room through
   * the traffic system instead of standing on the escape. Ten shields
   * or less with three friendly warriors on top. */
  def clearsEscape(shieldPoints: Int, mateCount: Int): Boolean =
    shieldPoints <= 10 && mateCount >= 3

  /** Early press (owner order, ZealDrag_v_LingsHydra): fast blades closing
   * through the chase band press a cooling PvZ gun even under guns -
   * waiting for contact donates the surround. Loaded guns keep the plant
   * below; only cooling hulls yield early. PvP keeps the contact rule
   * untouched. */
  def pressesEarly(pvzDuel: Boolean, cooling: Boolean, meleeChase: Boolean): Boolean =
    pvzDuel && cooling && meleeChase

  /** Ling press (owner order, Drag_v_LingsUpg): a PvZ dragoon with
   * seven-plus frames on the gun and a Zergling inside 3.3 tiles
   * always yields - standing the trade against closing speedlings
   * donates the hull one volley at a time. No health, facing or chase
   * gates: the radius is the gate. Mirrors the early press beside it,
   * with its own bar instead of the chase band. */
  def pressesLings(profile: DragoonDuel, pvzDuel: Boolean, cooldownLeft: Int, lingClose33: Boolean): Boolean =
    pvzDuel && cooldownLeft >= profile.lingPressCooldownFrames && lingClose33

  /** Lone-gun caution (owner order, 15Drag_v_16Drag): a PvP dragoon
    * with no friendly blades around kites a cooling gun with scratched
    * shields - without the melee line the duel is donated. Zealot-framed
    * hulls keep the mirror hold instead. */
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

  /** Confirmed press, in tiles: no kite without an enemy this close. */
  val confirmedPressTiles: Double = 3.5

  /** Hydra kite floor, in frames: a gun this fresh holds its volley instead of yielding. */
  val hydraKiteCooldownFrames: Int = 20

  /** Hydra kite floor, in shield points: scratched shields yield, whole ones hold. */
  val hydraKiteShieldWound: Int = 8

  /**
   * Confirmed press (pure flags for the suite, owner order): kiting
   * needs an enemy inside three and a half tiles that can attack us
   * with the bonus - yielding ground to unthreatening proximity
   * donates it for free. Closing hydras press by nature, but a fresh
   * gun with whole shields holds its volley instead of yielding it.
   */
  def confirmsPress(nearestEnemyTiles: Double, enemyCanAttackWithBonus: Boolean, hydraClosing: Boolean, cooldownLeft: Int, shieldWound: Int): Boolean =
    enemyCanAttackWithBonus && (
      nearestEnemyTiles <= confirmedPressTiles ||
      (hydraClosing && (cooldownLeft > hydraKiteCooldownFrames || shieldWound > hydraKiteShieldWound)))

  /** Wounded duel (owner order, Drag_v_LingsUpg): a PvZ dragoon at or
   * under the class floor kites a melee press inside 3.7 tiles until
   * the gun is loaded - standing nearly dead donates the hull, and a
   * loaded gun spends its volley instead of yielding ground for free. */
  val dragoonWoundedFleeHp: Int = 80

  /** Hydra-press wounded floor, in total HP (owner order, Drag_v_HydraUpg
    * A/B): the knob the 60/80/100/120 games tuned, scoped to hydra
    * pressure - a cooling dragoon under it yields instead of trading
    * nearly dead. Ling-only presses and other races keep the base floor
    * above until their own games name a number. */
  val dragoonWoundedFleeHydraHp: Int = 120

  /** Wounded-flee floor, in total HP (owner order): one method, never
   * two knobs - dragoons bill the tuned floor above, every other class
   * holds sixty until its own game names a number. */
  def woundedFleeHp(unitClass: UnitClass): Int =
    if (unitClass == Protoss.Dragoon) dragoonWoundedFleeHp else 60

  val woundedMeleeTiles: Double = 3.7
  def kitesWounded(pvzDuel: Boolean, pvpRules: Boolean, totalHp: Int, cooldownLeft: Int, meleeClose37: Boolean, woundHp: Int): Boolean =
    (pvzDuel || pvpRules) && totalHp <= woundHp && cooldownLeft > 0 && meleeClose37

  /** Outrange band, in tiles (owner order, Drag_v_HydraUpg): a wounded
    * press counts as answered once it falls past our own reach minus
    * this - inside it the blades still bill, outside it the walk-back
    * is wasted motion. */
  val woundedOutrangeTiles: Double = 0.3

  /** Wounded outranging (pure numbers for the suite, owner order,
    * Drag_v_HydraUpg): a dragoon strictly under the class floor with a
    * cooling gun keeps yielding while the press stands inside its own
    * reach minus three tenths - loaded guns and clear pressers belong
    * to the plant and the approach instead. The floor itself holds the
    * line like the melee bar above; the scope mirrors it (PvZ and
    * mirrors duel it out, Terran lines keep today's legs). A victim
    * that outranges us never draws the kite: kiting a longer gun
    * donates the trade, standing trades it - the duel spends the
    * volley instead. */
  def kitesWoundedOutranged(zergRules: Boolean, pvpRules: Boolean, totalHp: Int, cooldownLeft: Int, foeDistTiles: Double, ownRangeTiles: Double, woundHp: Int, outrangedVictim: Boolean): Boolean =
    (zergRules || pvpRules) && totalHp < woundHp && cooldownLeft > 0 && foeDistTiles <= ownRangeTiles - woundedOutrangeTiles && ! outrangedVictim

  /** One-touch no-attack (owner order, watched game): below 18 total
   * HP a zealot volley (2x8) kills - never plant the loaded gun with
   * blades inside 3.6 tiles, kite through it on the 12-tile stride
   * instead. Dragoon range is 4.0: a volley from 3.6+ lands while the
   * blades still have to walk, instead of trading the hull for the
   * shot. Cooling hulls belong to the wounded bar, open blades to the
   * plant. Shooting from safety only - applied at critical HP alone,
   * since it costs volleys whenever the gap stays shut. */
  val oneTouchHp: Int = 18
  val oneTouchTiles: Double = 3.6
  def kitesOneTouch(duel: Boolean, totalHp: Int, cooldownLeft: Int, nearestMeleeTiles: Double): Boolean =
    duel && totalHp < oneTouchHp && cooldownLeft <= 0 && nearestMeleeTiles <= oneTouchTiles

  /**
   * Finisher (pure hp for the suite): a volley that kills answers even
   * on one touch - withholding it donates the game for nothing, since
   * a dead foe answers nothing. Same vintage as the veto below.
   */
  def finisherKills(foeHp: Int, volleyDamage: Int): Boolean =
    foeHp <= volleyDamage

  /** Slowlot safety margin, in tiles (owner order, 1Drag_v_1Zeal,
    * PurpleWave BeDragoonVsSlowlot port): the margin is the threat's
    * walk-in plus a tile, minus half a tile for a committed chaser and
    * half the head-on component - a committed run reads closer than it
    * stands, a veering one reads farther. Pure tiles for the suite.
    */
  val slowlotBaseTiles: Double = 1.0
  val slowlotTargetTiles: Double = 0.5
  val slowlotClosingTiles: Double = 0.5

  def slowlotMarginTiles(walkTiles: Double, targeted: Boolean, closingDot: Double): Double =
    walkTiles + slowlotBaseTiles - (if (targeted) slowlotTargetTiles else 0.0) - slowlotClosingTiles * closingDot

  /** Required margin, in tiles (owner order, same port): two tiles
    * whole, growing a quarter tile per 14 hp lost - healthy hulls
    * yield before blades connect, bleeding hulls walk before the
    * blades arrive. The floor is the 1v1 bar: never take the swing. */
  val slowlotRequiredMaxTiles: Double = 4.0
  val slowlotRequiredStepTiles: Double = 0.25
  val slowlotHitsDivisor: Int = 14

  def slowlotRequiredTiles(totalHealth: Int): Double = {
    val hitsLeft = totalHealth / slowlotHitsDivisor
    math.max(2.0, slowlotRequiredMaxTiles - slowlotRequiredStepTiles * hitsLeft)
  }

  /** Slowlot release band, in tiles (rule 10): the hold releases past
    * the required margin plus this, never on the line - a hard edge
    * here flap-flops exactly like the veto band did. */
  val slowlotReleaseTiles: Double = 0.5

  /**
   * Slowlot hold (pure flags for the suite): yield while the margin is
   * blown, hold the side inside the release band, spend once past it.
   * No slowlot in reach reads as infinitely far, so fast blades bill
   * the volley now, never later.
   */
  def nextSlowlotHold(held: Boolean, marginTiles: Double, totalHealth: Int): Boolean = {
    val required = slowlotRequiredTiles(totalHealth)
    if (marginTiles < required) true
    else if (marginTiles >= required + slowlotReleaseTiles) false
    else held
  }

  private val slowlotHoldLatch = new Utilities.Latch

  /**
   * Crowded slowlot hold (owner order, Drag_v_Zeal): more than three
   * slow blades inside three tiles keep the hull yielding until at
   * most two stay inside three-two. Pure flags for the suite: entry
   * and release are a band, never a line.
   */
  def nextCrowdedHold(held: Boolean, near3: Int, near32: Int): Boolean =
    if (near3 > 3) true
    else if (near32 <= 2) false
    else held

  private val crowdedHoldLatch = new Utilities.Latch

  /**
   * Crowded hold (unit-keyed latch, one writer per frame vintage):
   * the pack dictates - a third blade walking in starts the yield,
   * thinning to two ends it. KiteSituation.read owns the single
   * update per frame, like the slowlot margin beside it. The band
   * itself lives in nextCrowdedHold above - one decision, never two.
   */
  def updateCrowdedHold(key: Int, near3: Int, near32: Int, boxed: Boolean = false): Boolean =
    crowdedHoldLatch(
      key,
      fires = nextCrowdedHold(held = false, near3, near32) && ! boxed,
      releases = ! nextCrowdedHold(held = true, near3, near32) || boxed)

  /**
   * Slowlot hold (unit-keyed latch, one writer per frame vintage): the
   * nearest slow blade dictates - a fast one mixed in bills the volley
   * now, never later. KiteSituation.read owns the single update per
   * frame; the verdict, the Volley stage and every other shooting leg
   * read the held side through VolleyHold.isAllowedToVolley. The band
   * itself lives in nextSlowlotHold above - one decision, never two.
   */
  def updateSlowlotHold(key: Int, marginTiles: Double, totalHealth: Int, boxed: Boolean = false): Boolean =
    slowlotHoldLatch(
      key,
      fires = nextSlowlotHold(held = false, marginTiles, totalHealth) && ! boxed,
      releases = ! nextSlowlotHold(held = true, marginTiles, totalHealth) || boxed)

  /** Mirror press (owner order, Dragoons_v_Zealots): a PvP dragoon with
   * seven-plus frames on the gun and enemy melee inside 3.4 tiles
   * always yields - standing lets blades close for free. No health,
   * facing or chase gates: the radius is the gate. */
  def pressesPvp(profile: DragoonDuel, pvpRules: Boolean, cooldownLeft: Int, meleeClose34: Boolean): Boolean =
    pvpRules && cooldownLeft >= profile.pvpPressCooldownFrames && meleeClose34

  /** Contact kite lock (owner order, 1Drag_v_1Zeal): a dragoon with
   * five-plus frames on the gun and enemy melee inside 2.8 tiles
   * always kites - walking those frames in on Walk or AttackMove
   * donates contact for nothing, and stopping the kite donates it.
   * No health, facing, chase or matchup gates: the radius plus the
   * gun is the whole rule, fresh shields included. Sits above every
   * plant and hold: cooling contact never plants, never stands - it
   * yields until the gun is loaded or the blades leave the band,
   * whichever the ladder reads first. */
  val contactKiteCooldownFrames: Int = 5

  def pressesContact(isDragoon: Boolean, cooldownLeft: Int, meleeClose28: Boolean, hasVictim: Boolean): Boolean =
    isDragoon && cooldownLeft >= contactKiteCooldownFrames && meleeClose28 && hasVictim

  /** Hydra press (owner order, ZealDrag_v_LingsHydra): a wounded PvZ
   * dragoon yields to hydras closing inside the chase band instead of
   * trading the whole cooldown standing - shields at forty or less with
   * the gun still nine-plus frames from firing. Whole hulls hold their
   * volleys, loaded guns spend them first, mirrors never see this. */
  val hydraFleeShields: Int = 40
  val hydraFleeCooldown: Int = 9
  def fleesHydras(pvzDuel: Boolean, shieldPoints: Int, cooldownLeft: Int, hydraClosing: Boolean): Boolean =
    pvzDuel && shieldPoints <= hydraFleeShields && cooldownLeft >= hydraFleeCooldown && hydraClosing

  /** Terran press (owner order): a cooling PvT dragoon yields to guns
   * closing inside the chase band instead of trading the whole cooldown
   * standing - same shape as the early melee press, only the chaser is
   * a gun. Loaded guns spend their volleys first; mirrors keep the
   * contact rule. */
  def pressesTerran(pvtDuel: Boolean, cooling: Boolean, gunsClosing: Boolean): Boolean =
    pvtDuel && cooling && gunsClosing

  /**
   * Fully healthy (pure numbers for the suite): shields within the
   * fresh bar and a whole hull - scratched paint still holds the line,
   * but a marked hull or a dented hull kites. One definition for the
   * seam and the gate, so both read the same verdict.
   */
  def isFullyHealthy(shieldWound: Int, hitPoints: Int, maxHitPoints: Int, woundBar: Int): Boolean =
    shieldWound <= woundBar && hitPoints >= maxHitPoints

  /**
   * Healthy hold (owner order): a fully healthy hull with nothing
   * inside the contact band holds instead of kiting - a fresh dragoon
   * trades free hits while the duel is still out of contact reach.
   */
  def holdsHealthyGround(fullyHealthy: Boolean, foeClose: Boolean): Boolean =
    fullyHealthy && ! foeClose

  /**
   * PvZ long-empty gun (owner order, 2DragUpg_v_3HydraUpg): a PvZ
   * dragoon with a long-empty gun always yields while cooling -
   * standing the trade against closing hydras donates the hull.
   * Exceptions only: an AlwaysAttack prey on the pick, a victim that
   * outranges us, and masonry (unless dying, which needs no press -
   * buildings never chase). One implementation for the verdict and
   * the kite gate, so the gate never vetoes what the verdict orders.
   */
  def yieldsCooldownGun(
    profile: DragoonDuel,
    isDragoon: Boolean,
    zergRules: Boolean,
    hasVictim: Boolean,
    cooldownLeft: Int,
    preyVictim: Boolean,
    outrangedVictim: Boolean,
    fullyHealthy: Boolean,
    foeClose: Boolean,
    anchorIsBuilding: Boolean,
    meleeChase: Boolean,
    hydraClosing: Boolean,
    gunsNear: Boolean,
    totalHealth: Int): Boolean = {
    if ( ! isDragoon || ! zergRules || ! hasVictim) return false
    if (preyVictim || outrangedVictim) return false
    if (holdsHealthyGround(fullyHealthy, foeClose)) return false

    val longEmpty = cooldownLeft >= profile.pvzKiteCooldownFrames
    val woundedEmpty = cooldownLeft >= profile.pvzWoundedKiteCooldownFrames && totalHealth <= profile.sturdyHullHp
    if ( ! longEmpty && ! woundedEmpty) return false
    if (anchorIsBuilding) return profile.isSeriouslyWounded(totalHealth)

    meleeChase || hydraClosing || gunsNear
  }

  /** Rim hold (owner order, ZealDrag_v_LingsHydra): a PvZ dragoon whose
   * designated victim sits inside its own reach holds the firing
   * position instead of yielding it - past the rim the yielded ground
   * buys no safety, only a walk back into the same shot. Holds only
   * with no melee inside the rim band, a hull sturdy enough to tank
   * the exchange or nothing reaching it even with the bonus, and the
   * victim truly in range. Near-dead flight and contact legs own their
   * frames untouched; loaded volleys plant before this ever runs. */
  def holdsRim(
    profile: DragoonDuel,
    pvzDuel: Boolean,
    meleeWithinRim: Boolean,
    totalHealth: Int,
    nothingReachesWithBonus: Boolean,
    victimInRange: Boolean): Boolean =
    pvzDuel && ! meleeWithinRim &&
      (totalHealth > profile.sturdyHullHp || nothingReachesWithBonus) &&
      victimInRange

  def kitesWhileCooling(profile: DragoonDuel, pvp: Boolean, cooldownLeft: Int, enemyPressing: Boolean): Boolean =
    pvp && cooldownLeft >= profile.mildCooldown && enemyPressing

  def skipKiting(profile: KiteProfile, minerals: Int): Boolean =
    minerals >= profile.richBankMinerals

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
    if (isCriticallyWounded(profile, totalHealth)) return cooldownLeft > profile.criticalCooldown
    if (totalHealth < profile.kiteVsRangedHp) return cooldownLeft > profile.loadedCooldownFrames

    false
  }

  /** Wounded units never hold fire for the volley while exposed. */
  def exemptFromVolley(profile: KiteProfile, totalHealth: Int): Boolean =
    isSeriouslyWounded(profile, totalHealth)

  def holdAgainstBuildings(anchorIsBuilding: Boolean): Boolean = anchorIsBuilding

  // Contact rules.

  /** Absolute contact rule: a cooling, bleeding dragoon with blades on top always yields. */
  def mustFleeContact(profile: DragoonDuel, cooldownLeft: Int, meleeContact: Boolean, totalHealth: Int): Boolean =
    meleeContact && cooldownLeft >= profile.contactCooldownFrames && totalHealth < profile.contactHp

  def mustHideFromTemplar(profile: DragoonDuel, cooldownLeft: Int, templarNear: Boolean): Boolean =
    templarNear && cooldownLeft >= profile.imminentVolleyFrames

  // Near-dead and plant discipline.

  def isNearDead(profile: DragoonDuel, shieldPoints: Int, maxShields: Int): Boolean =
    maxShields > 0 && shieldPoints <= profile.nearDeadShields

  /** Any shield scratch: the line owns whole hulls, the duel owns marked ones. */
  def isWounded(shieldPoints: Int, maxShields: Int): Boolean =
    maxShields > 0 && shieldPoints < maxShields

  def shouldPlant(profile: DragoonDuel, cooldownLeft: Int, hasHittable: Boolean, shieldPoints: Int, maxShields: Int, hasMeleeNearby: Boolean): Boolean =
    hasHittable && ! hasMeleeNearby && ! isNearDead(profile, shieldPoints, maxShields) && isWounded(shieldPoints, maxShields) && cooldownLeft <= profile.imminentVolleyFrames

  def shouldFleeNearDead(profile: DragoonDuel, shieldPoints: Int, maxShields: Int, enemyInMargin: Boolean, hasMeleeNearby: Boolean): Boolean =
    enemyInMargin && hasMeleeNearby && isNearDead(profile, shieldPoints, maxShields)

  /** Bleeding hulls hold their loaded volleys outside the floor. */
  def holdsShot(profile: DragoonDuel, totalHealth: Int, nearestMeleeTiles: Double): Boolean =
    ! isSeriouslyWounded(profile, totalHealth) || nearestMeleeTiles >= profile.nearDeadTiles

  def fleesFirst(profile: DragoonDuel, totalHealth: Int, nearestMeleeTiles: Double): Boolean =
    isSeriouslyWounded(profile, totalHealth) && nearestMeleeTiles <= profile.chaseTiles

  def plantsFromEdge(profile: DragoonDuel, totalHealth: Int, nearestMeleeTiles: Double, atEdge: Boolean): Boolean =
    ! fleesFirst(profile, totalHealth, nearestMeleeTiles) || atEdge

  // Yield steps.

  /** Walk-back inside the cooldown (pure frames for the suite): full
    * cooldown minus reaction, times top speed, floored at zero. What a
    * hull covers backing off while cooling - the paced floor below
    * never drops under it, so a fresh hull still paces instead of
    * standing. */
  def walkbackPixels(cooldownLeft: Int, topSpeedPixels: Double, latencyFrames: Int): Double =
    Math.max(0, cooldownLeft - (latencyFrames + 2)) * topSpeedPixels

  /** Contact floor: under blades the yield takes the paced step over the wound want, never below it. */
  def contactYield(woundWantPixels: Double, pacedPixels: Double): Double =
    Math.max(woundWantPixels, pacedPixels)

  /** Loaded-gun floor, in total HP (owner order, 1Drag_v_1Zeal): a hull
   * this healthy with its gun loaded and a victim it can hit never
   * kites - it plants the volley instead of yielding ground it could
   * shoot from. The kite leg would own the frame and the VolleyWaste
   * ledger would never see the forgone shot, so the verdict never
   * yields it. */
  val loadedPlantHp: Int = 40

  def plantsLoadedVolley(cooldownLeft: Int, totalHealth: Int, hasVictim: Boolean, hasHittable: Boolean): Boolean =
    hasVictim && hasHittable && cooldownLeft <= 0 && totalHealth >= loadedPlantHp

  /** Pack plant (owner order, Drag_v_Zeal grind): a blown margin with
    * the pack formed plants instead of kiting - the press is shared
    * across live mates and their volleys finish what one hull starts,
    * while a lone hull kiting the same margin only donates the cycle.
    * Two live dragoon mates minimum (1v1 mateless hulls never read it,
    * so the bar cannot move); the crowd veto stays (a surround still
    * belongs to the pack, never to a plant).
    */
  val packPlantMates: Int = 2

  def plantsWithPack(dragoonMatesCount: Int): Boolean =
    dragoonMatesCount >= packPlantMates

  /** Edge-capped yield: the step never walks past the gun's own reach minus the edge margin. */
  def edgeCappedYield(stepPixels: Double, distTiles: Double, rangeTiles: Double, edgeTiles: Double): Double =
    Math.min(stepPixels, Math.max(0.0, rangeTiles - edgeTiles - distTiles) * 32.0)

  /** Nearer-step abort (pure pixels for the suite): a kite step landing
   * closer to the foe than it starts is a mis-set - the leg stands down
   * instead of walking into contact. Equal holds (a zero step plants). */
  def abortsNearerStep(distDestPx: Double, distNowPx: Double): Boolean =
    distDestPx < distNowPx

  def shouldChase(distTiles: Double, chaseTiles: Double): Boolean =
    distTiles <= chaseTiles

  def shouldLeash(distFriendTiles: Double, leashTiles: Double, distFriendFoePx: Double, distUnitFoePx: Double, alignedAway: Boolean): Boolean =
    distFriendTiles > leashTiles && distFriendFoePx > distUnitFoePx && alignedAway

  def alignedAway(unitPx: Mathematics.Points.Pixel, friendPx: Mathematics.Points.Pixel, foePx: Mathematics.Points.Pixel): Boolean =
    (friendPx.x - unitPx.x) * (unitPx.x - foePx.x) + (friendPx.y - unitPx.y) * (unitPx.y - foePx.y) > 0

  def escapeYield(stepPixels: Double, escapeTiles: Double): Double =
    Math.max(stepPixels, escapeTiles * 32.0)

  def shouldRefreshHeading(profile: KiteProfile, lastFrame: Int, frame: Int): Boolean =
    frame < lastFrame || frame - lastFrame >= profile.steadyHoldFrames

  def holdsHeading(freshRadians: Double, heldRadians: Double, coneRadians: Double): Boolean =
    Math.abs(Maff.normalizePiToPi(freshRadians - heldRadians)) <= coneRadians

  /** Unthreatening-duel band, in tiles (owner order, DragZeal): past
    * this only a closing blade draws a kite - standing still or looking
    * away past seventy degrees is not closing. Sits just outside the
    * 2.0 slowlot floor, so the margin owns every frame inside it. */
  val unthreateningDuelTiles: Double = 2.1

  /** Stillness bar, in pixels per frame (owner order, same duel): the
    * same standstill the engage leg reads - a duelist gliding slower
    * than this is not pressing anyone. */
  val unthreateningStillPx: Double = 1.0

  /** Unthreatening press (pure flags for the suite): a dragoon holds
    * instead of kiting a melee duelist past the band that stands still
    * or looks away - the duel below owns those frames (shoot or close,
    * never yield). Inside the band, non-melee victims and
    * non-dragoons keep today's legs. */
  def holdsUnthreatening(isDragoon: Boolean, victimMelee: Boolean, distTiles: Double, victimStill: Boolean, victimFacingAway: Boolean): Boolean =
    isDragoon && victimMelee && distTiles > unthreateningDuelTiles && (victimStill || victimFacingAway)

  /** Stuck window, in frames (owner order, Drag_v_Zeal body-block):
    * move orders into a wall of blades go nowhere - trying to move
    * with an unchanged pixel past this long is the fan failing
    * physically instead of geometrically. Same four frames as the
    * formation stall nudge: a step covers tiles by then, and only a
    * glued hull still stands. */
  val stuckFrames: Int = 4

  def stuckToPlant(tryingToMove: Boolean, unchangedFrames: Int): Boolean =
    tryingToMove && unchangedFrames >= stuckFrames

  /** Arrived band, in pixels (owner order, 1v1 legs): a held spot
    * closer than this is stood-on, not a destination - holding it
    * would park the hull instead of steadying it. */
  val spotArrivedPx: Double = 32.0

  /** Spot hysteresis (pure pixels for the suite): the held destination
    * stands while the hull still walks somewhere near it - arrived
    * releases (a stood-on point is no destination), turned past the
    * cone releases (the duel faces a new fight), inside the cone
    * holds. The seam re-checks the gates (walkable, reasonable,
    * corridor, edge, away) beside this; the kernel only answers
    * whether the fresh pick still walks near the held one. */
  def holdsSpot(prevSpot: Pixel, from: Pixel, freshSpot: Pixel, coneRadians: Double): Boolean =
    from.pixelDistance(prevSpot) > spotArrivedPx &&
      holdsHeading(from.radiansTo(freshSpot), from.radiansTo(prevSpot), coneRadians)

  /** Wall slide, in radians: a cruise ending in a wall turns square along
    * it instead of pressing it - speed is useless into a dead end. */
  val wallSlideRadians: Double = Math.PI / 2

  /**
   * Pick the wall-slide side (pure flags for the suite): the free side
   * farther from the foe; ties go left. None when both slide rays are
   * blocked - press and volley, there is nowhere to slide to.
   */
  def pickWallSlide(leftBlocked: Boolean, rightBlocked: Boolean, leftFarther: Boolean): Option[Double] =
    if ( ! leftBlocked && (rightBlocked || leftFarther)) Some(wallSlideRadians)
    else if ( ! rightBlocked) Some(-wallSlideRadians)
    else None

  /** Runway depth past a flee point, in tiles (owner order, 1DragWounded):
   * slide and scan rays read ten - a perpendicular wall or a tree line
   * anywhere on a candidate ray turns the flight into a pocket and the
   * volley after never comes. The straight cruise reads its own
   * twelve-tile ray instead (rayClear below). */
  val runwayNearTiles: Double = 2.0
  val runwayFarTiles: Double = 10.0

  /**
   * Runway check (pure geometry over a walkability read): every whole
   * tile from the flee point out to the far depth must stay walkable,
   * or running on parks the next flight in a pocket and the volley
   * after it never comes. The seam feeds live tile reads; suites pin a
   * wall with a lambda. A zero-length ray checks the spot itself.
   */
  def hasRunway(from: Pixel, to: Pixel, walkable: Tile => Boolean): Boolean = {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val dist = math.hypot(dx, dy)
    val ux = if (dist <= 0) 0.0 else dx / dist
    val uy = if (dist <= 0) 0.0 else dy / dist
    val steps = math.max(1, math.round(runwayFarTiles).toInt)
    (1 to steps).forall(i => {
      val along = i * 32.0
      walkable(Pixel((to.x + ux * along).toInt, (to.y + uy * along).toInt).tile)
    })
  }

  /**
   * Flee direction check (owner order, 1DragWounded): a flee point
   * closer to the chaser than we stand is not an escape - it walks
   * into the mouth. Lateral holds keep the range; only strictly
   * closer fails the spot so the search looks elsewhere instead.
   */
  def fleesAway(from: Pixel, to: Pixel, foe: Pixel): Boolean =
    to.pixelDistance(foe) >= from.pixelDistance(foe)

  /** Roam-scan fan, in rays: when the straight cruise and both square
   * turns are gone, sample the ring and take the farthest safe ray. */
  val scanDirs: Int = 8

  /** Map-edge margin, in tiles: escape rays ending inside this of the
   * border herd the hull into the edge instead of away from the
   * chase - 1Drag_v_4Zeal died on the east edge running from four
   * zealots. Inside the margin reads as blocked, so the ring picks
   * an inland ray instead. */
  val edgeMarginTiles: Int = 4

  /** Edge-clear (pure tiles for the suite): endpoints outside the
   * margin on all four sides count, border-hugging ones do not. */
  def clearOfEdge(tileX: Int, tileY: Int, mapTilesW: Int, mapTilesH: Int, marginTiles: Int = edgeMarginTiles): Boolean =
    tileX >= marginTiles && tileY >= marginTiles && tileX < mapTilesW - marginTiles && tileY < mapTilesH - marginTiles

  /**
   * Open directions (pure count for the suite): how many ring rays run
   * clear past the horizon. Geometry never changes mid-game, so the
   * count reads the map once per spot instead of hiding in files. An
   * away vector narrows the count to onward rays (never back toward
   * the chaser): lateral orbits still count, retreats do not.
   */
  def escapesFrom(
    from: Pixel,
    walkable: Tile => Boolean,
    rays: Int = scanDirs,
    horizonTiles: Double = escapeStrideTiles,
    away: Option[(Double, Double)] = None): Int = {
    val cone = away.flatMap { case (ax, ay) =>
      val ad = math.hypot(ax, ay)
      // No direction to narrow to: a zero vector counts every ray instead
      // of dividing by zero into NaN silence.
      if (ad <= 0.0) None else Some((ax / ad, ay / ad))
    }
    (0 until rays).count(i => {
      val a = i * 2 * math.Pi / rays
      val ux = math.cos(a)
      val uy = math.sin(a)
      val onward = cone.forall { case (cx, cy) => ux * cx + uy * cy >= 0.0 }
      val steps = math.max(1, math.round(horizonTiles).toInt)
      onward && (1 to steps).forall(s => {
        val along = s * 32.0
        walkable(Pixel((from.x + ux * along).toInt, (from.y + uy * along).toInt).tile)
      })
    })
  }

  /**
   * Onward escape (pure flags for the suite, owner order, 1Drag_v_4Zeal):
   * the backtrack toward the chaser is no escape - a pocket mouth
   * reads open because the way back is clear, but fleeing is about
   * the way forward. At least one clear ray with a component away
   * from the foe, or the candidate herds the hull into the trap one
   * stride at a time.
   */
  def onwardEscape(from: Pixel, foe: Pixel, walkable: Tile => Boolean, rays: Int = scanDirs, horizonTiles: Double = escapeStrideTiles): Boolean = {
    val ax = from.x - foe.x
    val ay = from.y - foe.y
    if (ax == 0 && ay == 0) return true

    escapesFrom(from, walkable, rays, horizonTiles, away = Some((ax.toDouble, ay.toDouble))) >= 1
  }

  /**
   * Corridor check (pure geometry over the resource seam): every tile
   * of the ray must clear every mineral and geyser ring - a clear
   * destination past a mineral line still walks the hull through the
   * field. Used by the scan and the cruise alike, so the flight never
   * enters what the endpoint ban alone cannot see.
   */
  def corridorClear(from: Pixel, to: Pixel, minerals: Seq[Pixel], geysers: Seq[Pixel]): Boolean = {
    val dist = from.pixelDistance(to)
    val steps = math.max(1, math.round(dist / 32.0).toInt)
    val dx = if (dist <= 0) 0.0 else (to.x - from.x) / dist
    val dy = if (dist <= 0) 0.0 else (to.y - from.y) / dist
    (0 to steps).forall(i => {
      val along = i * 32.0
      IsReasonablePositionToRun.clearOfResources(
        Pixel((from.x + dx * along).toInt, (from.y + dy * along).toInt),
        minerals,
        geysers)
    })
  }

  /**
   * Escape scan (pure geometry over walkability reads): sample a ring
   * of rays around the hull and take the walkable, runway-clear pixel
   * farthest from the chaser. Resource-adjacent candidates never win
   * (owner order, 1Drag_v_4Zeal): a mineral clump on the best ray sends
   * the flight around the fields instead of wedging between them.
   * Deterministic (fixed ring, first max wins), so the pick holds
   * instead of jittering while the chaser moves. Boxed-in finds nothing
   * and the press stands its ground.
   */
  def scanEscape(
    from: Pixel,
    foe: Pixel,
    stridePx: Double,
    walkable: Tile => Boolean,
    minerals: Seq[Pixel] = Seq.empty,
    geysers: Seq[Pixel] = Seq.empty): Option[Pixel] = {
    val cands = (0 until scanDirs).map(i => {
      val a = i * 2 * math.Pi / scanDirs
      from.radiateRadians(a, stridePx)
    }).filter(p =>
      walkable(p.tile) && hasRunway(from, p, walkable) &&
        IsReasonablePositionToRun.clearOfResources(p, minerals, geysers) &&
        corridorClear(from, p, minerals, geysers) &&
        onwardEscape(p, foe, walkable))
    cands.reduceOption((a, b) => if (a.pixelDistance(foe) >= b.pixelDistance(foe)) a else b)
  }

  /** Escape stride, in tiles (owner order, watched game): run 12 tiles
   * straight or subtly near it - the horizon that steadies the heading
   * instead of spinning it. Longer strides commit through the
   * order-continuation dedup (no re-issue inside the cone), so
   * direction changes stay subtle while the chaser still gets
   * re-aimed every stride. */
  val escapeStrideTiles: Double = 12.0

  /**
   * Escape fallback strides, in tiles (owner order, Drag_v_Zeal mill):
   * when no full stride fits, shorten instead of standing - six tiles,
   * then three, best first. A short real step beats a frozen hull, and
   * the nearer-step veto below still refuses steps toward the foe.
   */
  val escapeFallbackTiles: Seq[Double] = Seq(6.0, 3.0)

  /**
   * Crowd valve (owner order, Drag_v_Zeal mill): when even the short
   * strides find nothing, take up to this many nearest foes inside
   * this radius and walk this far straight away from their centroid -
   * the last resort before standing, never into the foe by
   * construction (the caller still checks walkable, reachable and
   * farther-than-now, and the nearer-step veto stands behind it).
   */
  val crowdValveRadiusTiles: Double = 6.0
  val crowdValveFoes: Int = 2
  val crowdValveTiles: Double = 4.0

  /** Centroid flee spot (pure pixels for the suite): the point a full
   * stride past our pixel on the ray away from the foes centroid.
   * Empty foes read as our own pixel - the caller only calls it with
   * a live pack, never blind. */
  def centroidAway(own: Pixel, foes: Seq[Pixel], stridePx: Double): Pixel = {
    if (foes.isEmpty) return own

    val cx = foes.map(_.x.toDouble).sum / foes.size
    val cy = foes.map(_.y.toDouble).sum / foes.size
    val base = own.radiansTo(Pixel(cx.toInt, cy.toInt))
    own.radiateRadians(base + math.Pi, stridePx)
  }

  /**
   * Last resort (owner order, Drag_v_Zeal): one tile straight away
   * from the nearest melee foe - a real step beats a frozen hull, and
   * the nearer-step veto at the call site still refuses steps toward
   * the designated victim. The caller only calls it with a live
   * blade; same-spot reads radiate south by construction.
   */
  def fleeMelee(own: Pixel, foe: Pixel, tiles: Double = 1.0): Pixel = {
    val base = own.radiansTo(foe)
    own.radiateRadians(base + math.Pi, tiles * 32.0)
  }

  /**
   * Straight ray check (pure geometry over a walkability read): every
   * whole tile 1..tiles from the hull along the ray stays walkable.
   * The horizon IS the check - a wall anywhere on it turns the cruise
   * subtly instead of pressing in. A zero-length ray checks the spot
   * itself.
   */
  def rayClear(from: Pixel, to: Pixel, walkable: Tile => Boolean, tiles: Double = escapeStrideTiles): Boolean = {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val dist = math.hypot(dx, dy)
    if (dist <= 0) return walkable(from.tile)

    val ux = dx / dist
    val uy = dy / dist
    val steps = math.max(1, math.round(tiles).toInt)
    (1 to steps).forall(i => {
      val along = i * 32.0
      walkable(Pixel((from.x + ux * along).toInt, (from.y + uy * along).toInt).tile)
    })
  }

  /** Shallow escape step, in radians: 15 degrees. Square spins lose the
   * loop (watched game) - adjust subtly first, square only when every
   * subtle ray is gone. */
  val shallowRadians: Double = math.Pi / 12
  val shallowSteps: Int = 2

  /**
   * Escape turn pick (pure geometry over a clearance read): the
   * straight cruise first, then subtle turns alternating to the
   * foe-far side, out to two shallow steps - square is NOT here, it
   * stays the proven last resort below. Deterministic (fixed order,
   * first clear wins), so the pick holds instead of jittering while
   * the chaser moves. Nothing clear returns None and the slide below
   * owns the frame.
   */
  def pickEscapeTurn(from: Pixel, baseRadians: Double, stridePx: Double, preferLeft: Boolean, clear: Pixel => Boolean): Option[Double] =
    escapeTurnLadder(preferLeft).collectFirst { case t if clear(from.radiateRadians(baseRadians + t, stridePx)) => t }

  /** Escape ladder (pure order for the suite): straight first, then
    * subtle turns alternating to the foe-far side. Shared with the
    * previous-destination preference below, so the fan and the hold
    * rank the same turns. */
  def escapeTurnLadder(preferLeft: Boolean): Seq[Double] = {
    val lefts = (1 to shallowSteps).map(i => i * shallowRadians)
    val rights = (1 to shallowSteps).map(i => -i * shallowRadians)
    0.0 +: (if (preferLeft) lefts.zip(rights).flatMap(p => Seq(p._1, p._2))
    else rights.zip(lefts).flatMap(p => Seq(p._1, p._2)))
  }

  /** Previous-destination preference (pure pixels for the suite):
    * nearest candidate to where the hull already walks wins -
    * re-deriving the side every frame from a jittering chaser turns
    * forever instead of cruising, so the fan commits to the target it
    * has instead of voting a new one. Ties keep the earlier turn
    * (the ladder order above), emptiness stays empty. Distances arrive
    * precomputed by the seam (ground pixels, never air cuts past legs). */
  def nearestToPrev(candidates: Seq[(Pixel, Double)]): Option[Pixel] =
    candidates.reduceOption((a, b) => if (a._2 <= b._2) a else b).map(_._1)

  // Duel ownership.

  def duelInReach(hasContact: Boolean, hasHittable: Boolean, seenNear: Boolean): Boolean =
    hasContact || hasHittable || seenNear

  def loneBladeDuel(gunsNear: Boolean, meleeChase: Boolean, melee: Boolean): Boolean =
    ! gunsNear && meleeChase && ! melee

  def shouldTradeContact(unitTopSpeed: Double, fastestBladeSpeed: Double): Boolean =
    fastestBladeSpeed >= unitTopSpeed

  // Blade duel (melee specialists read the same engine).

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
}
