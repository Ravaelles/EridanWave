package Micro.Actions.Combat.Decisioning.Kiting

import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass

/**
 * Wound ladder (owner order: one question per wound): how hurt the hull is
 * and which floors that trips - mirror blades, serious/critical wounds,
 * flee floors, near-dead marks, one-touch. Pure numbers in, no game reads;
 * split from KiteEngine so the wound question has one home.
 */
object KiteWounds {
  /** Mirror-blade floor, in total HP (owner order, 4+3Zeal): a PvP
   * zealot above sixty never kites - kiting a mirror blade donates the
   * trade while the chaser swings for free, only dying blades yield. */
  val mirrorBladeNoKiteHp: Int = 60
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

  /** Shield kite, in shields (owner order, 16Drag_v_16Drag): down to
    * forty shields with eight-plus frames on the gun the hull always
    * yields - a half-shield hull trading against fresh guns donates
    * itself while its own gun is still out. Same PvZ/mirror scope as
    * the wounded bars beside it; loaded guns spend instead of yielding. */
  /** Deep-shield kite, in shields (owner order, 16Drag_v_16Drag A/B):
    * a hull that burned through to twenty shields with twelve-plus
    * frames on the gun yields - past this point the next trade kills,
    * so the hull banks the hull instead of donating it. */
  val shieldKiteDeepShields: Int = 20

  val shieldKiteDeepCooldown: Int = 12

  /** Holed-hull kite, in total HP (owner order, 16Drag_v_16Drag A/B):
    * at eighty total HP with six-plus frames on the gun the hull yields
    * however intact its shields look - hit points never come back, so a
    * holed hull spends nothing standing. */
  val hullKiteHp: Int = 80

  val hullKiteCooldown: Int = 6

  def kitesShields(pvzDuel: Boolean, pvpRules: Boolean, shieldPoints: Int, totalHp: Int, cooldownLeft: Int, outrangedVictim: Boolean): Boolean =
    (pvzDuel || pvpRules) && ! outrangedVictim && (
      (shieldPoints <= shieldKiteDeepShields && cooldownLeft >= shieldKiteDeepCooldown) ||
      (totalHp <= hullKiteHp && cooldownLeft >= hullKiteCooldown))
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
   * Fully healthy (pure numbers for the suite): shields within the
   * fresh bar and a whole hull - scratched paint still holds the line,
   * but a marked hull or a dented hull kites. One definition for the
   * seam and the gate, so both read the same verdict.
   */
  def isFullyHealthy(shieldWound: Int, hitPoints: Int, maxHitPoints: Int, woundBar: Int): Boolean =
    shieldWound <= woundBar && hitPoints >= maxHitPoints
  /** Wounded units never hold fire for the volley while exposed. */
  def exemptFromVolley(profile: KiteProfile, totalHealth: Int): Boolean =
    isSeriouslyWounded(profile, totalHealth)
  def isNearDead(profile: DragoonDuel, shieldPoints: Int, maxShields: Int): Boolean =
    maxShields > 0 && shieldPoints <= profile.nearDeadShields
  /** Any shield scratch: the line owns whole hulls, the duel owns marked ones. */
  def isWounded(shieldPoints: Int, maxShields: Int): Boolean =
    maxShields > 0 && shieldPoints < maxShields
}
