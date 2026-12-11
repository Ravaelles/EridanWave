package Micro.Actions.Combat.Decisioning.Kiting

import Debugging.VolleyWaste

/**
 * Loaded volleys (owner order): what a loaded gun does - holds, plants,
 * finishers, pack volleys. Pure flags in, no game reads;
 * split from KiteEngine so the volley question has one home.
 */
object KiteVolley {
  def holdsForVolley(profile: DragoonDuel, cooldownLeft: Int): Boolean =
    cooldownLeft <= profile.loadedCooldownFrames
  def holdsTheEdge(profile: KiteProfile, distTiles: Double, rangeTiles: Double): Boolean =
    distTiles >= rangeTiles - profile.kiteEdgeTiles
  def holdsFire(profile: DragoonDuel, cooldownLeft: Int, hitPoints: Int, enemyClose: Boolean): Boolean =
    cooldownLeft <= profile.contactCooldownFrames && hitPoints >= profile.sturdyHullHp && ! enemyClose
  def holdsVolley(profile: DragoonDuel, cooldownLeft: Int, totalHealth: Int): Boolean =
    cooldownLeft >= profile.volleyHoldCooldown && totalHealth > profile.sturdyHullHp

  // Kite gates.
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
  def holdAgainstBuildings(anchorIsBuilding: Boolean): Boolean = anchorIsBuilding

  // Contact rules.
  def shouldPlant(profile: DragoonDuel, cooldownLeft: Int, hasHittable: Boolean, shieldPoints: Int, maxShields: Int, hasMeleeNearby: Boolean): Boolean =
    hasHittable && ! hasMeleeNearby && ! KiteWounds.isNearDead(profile, shieldPoints, maxShields) && KiteWounds.isWounded(shieldPoints, maxShields) && cooldownLeft <= profile.imminentVolleyFrames
  /** Bleeding hulls hold their loaded volleys outside the floor. */
  def holdsShot(profile: DragoonDuel, totalHealth: Int, nearestMeleeTiles: Double): Boolean =
    ! KiteWounds.isSeriouslyWounded(profile, totalHealth) || nearestMeleeTiles >= profile.nearDeadTiles
  def plantsFromEdge(profile: DragoonDuel, totalHealth: Int, nearestMeleeTiles: Double, atEdge: Boolean): Boolean =
    ! KiteRetreat.fleesFirst(profile, totalHealth, nearestMeleeTiles) || atEdge

  // Yield steps.

  /** Walk-back inside the cooldown (pure frames for the suite): full
    * cooldown minus reaction, times top speed, floored at zero. What a
    * hull covers backing off while cooling - the paced floor below
    * never drops under it, so a fresh hull still paces instead of
    * standing. */
  /** Loaded-gun floor, in total HP (owner order, 1Drag_v_1Zeal): a hull
   * this healthy with its gun loaded and a victim it can hit never
   * kites - it plants the volley instead of yielding ground it could
   * shoot from. The kite leg would own the frame and the VolleyWaste
   * ledger would never see the forgone shot, so the verdict never
   * yields it. */
  val loadedPlantHp: Int = 40
  def plantsLoadedVolley(cooldownLeft: Int, totalHealth: Int, hasVictim: Boolean, hasHittable: Boolean): Boolean =
    hasVictim && hasHittable && cooldownLeft <= 0 && totalHealth >= loadedPlantHp

  /** Wedged-plant floor, in total HP (owner order, 16Drag_v_16Drag):
    * a hull healthier than this never donates loaded volleys to a
    * blocked walk - it plants and spends instead. Below it the kite
    * and the duel keep their verdicts about yielding ground. */
  val wedgedPlantHp: Int = 80

  /**
   * Wedged plant (pure numbers for the suite, owner order,
   * 16Drag_v_16Drag): a healthy loaded dragoon going nowhere with
   * something hittable plants its volley instead of grinding the same
   * blocked ray - Move orders never shoot, so a stuck walk donates
   * every volley until the hull dies silent. Melee closes instead of
   * planting; dying hulls kite or march.
   */
  def plantsWedgedVolley(isDragoon: Boolean, totalHealth: Int, cooldownLeft: Int, hasHittable: Boolean, movedTilesLookback: Double): Boolean =
    isDragoon && totalHealth > wedgedPlantHp && cooldownLeft <= 0 && hasHittable && movedTilesLookback < VolleyWaste.idleDriftTiles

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

  /** Duo survival plant (owner order, 2Drag_v_3Zeal): exactly one live
    * dragoon mate is the whole pack here - the duo plants its loaded
    * volleys together instead of kiting alone into sequential 1v2s.
    * Shared volleys flip the math while lone kites donate it one hull
    * at a time. The loaded-gun floor still binds (a near-dead hull
    * donates standing) and the crowd veto stays (a surround belongs to
    * the pack, never to a plant). Two-plus mates keep the pack plant
    * above; mateless hulls keep the lone kite.
    */
  val duoPlantMates: Int = 1
  def plantsDuoWithMate(dragoonMatesCount: Int): Boolean =
    dragoonMatesCount == duoPlantMates
}
