package starengine

import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import bwapi.UpgradeType

/**
 * A body in the StarEngine world: state only, never decisions. Speeds,
 * reaches, damage and cooldowns come straight from the unit's class
 * (UnitType tables - no hardcoded movement numbers, the one rule of this
 * engine). Pixels everywhere, like the game reports them. Simplifications,
 * all documented here: constant top speed with instant stops (no
 * acceleration or braking), one pooled hit-point bar by default (the
 * opt-in shield split in World.splitShields divides it when a scenario
 * needs real shields), instant damage on the firing frame (no
 * projectiles, no scarab flight), radial splash as full-plus-half (no
 * divisor ladder), storms as instant flat damage in the cast frame (no
 * lingering field).
 */
final class Body(val kind: UnitClass, var x: Double, var y: Double, var hp: Double) {

  var cooldownLeft: Int = 0

  /**
   * Last frame this body took damage (-1 when never hit): the engine
   * stamps it in the gun phase, pilots read it through World's
   * underAttack query - the stand-in for BWAPI's sticky isUnderAttack
   * flag, which outlives the exact damage frame too.
   */
  var lastDamageFrame: Int = -1

  /**
   * Fog-of-war knowledge (engine-owned, owner order): the
   * opponent has had this body inside some living unit's sight
   * at least once (`seenByOpponent`, sticky memory), with the
   * frame and pixel of the last sighting. World stamps it at
   * the top of every step from real sight ranges; pilots that
   * must not be omniscient read `knownFoes`/`visibleFoes`
   * instead of the raw body lists, exactly like production
   * matchups read likelyStillThere memories. Unseen bodies
   * read lastSeenFrame -1 until first sighted.
   */
  var seenByOpponent: Boolean = false
  var lastSeenFrame: Int = -1
  var lastSeenX: Double = 0.0
  var lastSeenY: Double = 0.0

  /** Spell energy (High Templars start scenarios charged at the
    * engine's 200 cap, everyone else at zero). */
  var energy: Int = if (kind == Protoss.HighTemplar) 200 else 0

  /**
   * Shield portion of the pooled bar (split-shields opt-in, see
   * World.splitShields): NaN reads pooled mode - the bar is one
   * pool and hp is all there is, exactly as before. World
   * initializes shields from the total on first step (shields
   * first, hull is hp - shields); damage soaks shields at the
   * unarmored value before spilling to hull at the armored
   * value, and shields regen after quiet (constants in World).
   * `hp` stays the TOTAL throughout, so lossFraction and every
   * existing read hold bit-for-bit in pooled mode.
   */
  var shields: Double = Double.NaN

  def shieldPoints: Double = if (shields.isNaN) 0.0 else shields

  /**
   * Construction state (opt-in per body, zero default = complete,
   * so existing suites read exactly as before): a body with
   * remainingBuildFrames > 0 is warping in - it cannot shoot,
   * and its warp ticks only once a builder has started it
   * (warpStarted, via the BuildAt directive beside the site)
   * and a completed pylon or Nexus powers its tile
   * (World.powered). Protoss warp-in needs the builder only to
   * start; then the field walks alone, like the game.
   */
  var remainingBuildFrames: Int = 0
  var warpStarted: Boolean = false

  def underConstruction: Boolean = remainingBuildFrames > 0
  def complete: Boolean = ! underConstruction

  /** Unarmored hit value this attacker deals (shields ignore armor). */
  def damageVsShields(victim: Body): Int = {
    val air = victim.kind.isFlyer
    math.max(1, (if (air) kind.effectiveAirDamage else kind.effectiveGroundDamage) + weaponLevel(air))
  }

  /**
   * Apply one hit from raw numbers (the engine's damage seam):
   * `full` is the unarmored value, `net` the armor-netted one.
   * Pooled mode subtracts net from the bar, exactly as before.
   * Split mode soaks shields at full first; any spill reaches
   * hull at the net rate scaled to the spilled fraction.
   */
  def takeHit(full: Int, net: Int): Unit = {
    if (shields.isNaN) {
      hp = math.max(0, hp - net)
    } else {
      val soaked = math.min(shields, full.toDouble)
      shields -= soaked
      val spill = full - soaked
      val hullHit = if (spill <= 0) 0 else math.max(1, math.ceil(net * spill / math.max(1, full)).toInt)
      hp = math.max(0, hp - soaked - hullHit)
    }
  }

  /**
   * Passive hulls never shoot: decoys that draw fire for the Reaver to
   * clear, mirroring hold-fire discipline. They still move, take damage
   * and count as targets.
   */
  var passive: Boolean = false

  /**
   * Completed upgrades (type -> level): the harness stand-in for
   * the production per-player upgrade state. Empty by default,
   * so every existing scenario keeps base numbers bit-for-bit.
   * Range mirrors CombatUnit's per-player caches (Singularity
   * Charge +64, U-238 +32, Charon air +96, Muscular +32);
   * weapon levels add per hit, armor subtracts per hit (pooled
   * hull+shield bar, so armor approximates hull-only reduction).
   * Cooldown modifiers (stim) are not modeled.
   */
  var upgrades: Map[UpgradeType, Int] = Map.empty

  def hasUpgrade(u: UpgradeType): Boolean = upgrades.getOrElse(u, 0) > 0

  private def rangeBonusPx(air: Boolean): Double =
    (if (kind == Protoss.Dragoon && hasUpgrade(UpgradeType.Singularity_Charge)) 64.0 else 0.0) +
    (if ((kind == Terran.Marine || kind == Terran.Bunker) && hasUpgrade(UpgradeType.U_238_Shells)) 32.0 else 0.0) +
    (if (kind == Terran.Goliath && air && hasUpgrade(UpgradeType.Charon_Boosters)) 96.0 else 0.0) +
    (if (kind == Zerg.Hydralisk && hasUpgrade(UpgradeType.Muscular_Augments)) 32.0 else 0.0)

  private def weaponLevel(air: Boolean): Int = {
    val types = kind.race match {
      case bwapi.Race.Protoss =>
        if (air) Seq(UpgradeType.Protoss_Air_Weapons) else Seq(UpgradeType.Protoss_Ground_Weapons)
      case bwapi.Race.Terran =>
        Seq(UpgradeType.Terran_Infantry_Weapons, UpgradeType.Terran_Vehicle_Weapons, UpgradeType.Terran_Ship_Weapons)
      case bwapi.Race.Zerg =>
        if (air) Seq(UpgradeType.Zerg_Flyer_Attacks) else Seq(UpgradeType.Zerg_Melee_Attacks, UpgradeType.Zerg_Missile_Attacks)
      case _ => Seq.empty
    }
    types.map(u => upgrades.getOrElse(u, 0)).reduceOption(_ max _).getOrElse(0)
  }

  private def armorLevel: Int = {
    val types = kind.race match {
      case bwapi.Race.Protoss =>
        if (kind.isFlyer) Seq(UpgradeType.Protoss_Air_Armor) else Seq(UpgradeType.Protoss_Ground_Armor)
      case bwapi.Race.Zerg =>
        if (kind.isFlyer) Seq(UpgradeType.Zerg_Carapace, UpgradeType.Zerg_Flyer_Carapace)
        else Seq(UpgradeType.Zerg_Carapace)
      case bwapi.Race.Terran =>
        val infantry = Set(Terran.Marine, Terran.Firebat, Terran.Medic, Terran.Ghost)
        val ships = Set(Terran.Wraith, Terran.Battlecruiser, Terran.ScienceVessel, Terran.Dropship)
        if (infantry.contains(kind)) Seq(UpgradeType.Terran_Infantry_Armor)
        else if (ships.contains(kind)) Seq(UpgradeType.Terran_Ship_Plating)
        else Seq(UpgradeType.Terran_Vehicle_Plating)
      case _ => Seq.empty
    }
    types.map(u => upgrades.getOrElse(u, 0)).reduceOption(_ max _).getOrElse(0)
  }

  /**
   * Cloaked hulls cannot be shot without detection (mirrors cloak plus
   * detector coverage): guns skip them unless a live foe detector's
   * sight reaches them (see World's detectorsRevealing). Off by default,
   * so scenarios without the concept behave exactly as before.
   */
  var cloaked: Boolean = false

  /**
   * Burrowed hulls (lurkers underground): rooted - orders stand
   * but the body never moves while burrowed (flyers cannot
   * burrow) - and hidden exactly like cloak: guns skip them
   * unless a detector reveals them, fog stamps skip them
   * likewise, while the hull itself still shoots (the lurker
   * ambush). Off by default, like cloak.
   */
  var burrowed: Boolean = false

  /**
   * Transport carrying this body (loaded cargo rides, never shoots and
   * cannot be hit - BW-faithful, like the engine's other documented
   * simplifications). Point bodies board by center distance; see
   * World.BoardRangePx.
   */
  var transport: Option[Body] = None

  def loaded: Boolean = transport.isDefined

  def alive: Boolean = hp > 0

  def maxHp: Double = kind.maxTotalHealth

  def lossFraction: Double = (maxHp - hp) / maxHp

  /**
   * Per-body top-speed override (opt-in, NaN = class table): the
   * speedling scenario runs Metabolic Boost without modeling the
   * upgrade in the class table. World movement reads `speed`, so
   * the override is the single seam; pooled suites never set it.
   */
  var speedOverride: Double = Double.NaN

  def speed: Double = if (speedOverride.isNaN) kind.topSpeed else speedOverride

  def rangeAgainst(foe: Body): Double = {
    val air = foe.kind.isFlyer
    (if (air) kind.pixelRangeAir else kind.pixelRangeGround) + rangeBonusPx(air)
  }

  def damageAgainst(foe: Body): Int = {
    val air = foe.kind.isFlyer
    val base = if (air) kind.effectiveAirDamage else kind.effectiveGroundDamage
    math.max(1, base + weaponLevel(air) - foe.armorLevel)
  }

  def cooldownAgainst(foe: Body): Int =
    if (foe.kind.isFlyer) kind.airDamageCooldown else kind.groundDamageCooldown

  def canHit(foe: Body): Boolean =
    foe.alive && damageAgainst(foe) > 0 && rangeAgainst(foe) > 0

  /**
   * Outer splash radius, in pixels (real BWAPI weapon data, Scarab for the
   * Reaver); 0 without ground radial splash. Flight is opt-in per
   * scenario (World.scarabFlight); unflagged shots land instantly,
   * per the approximation contract.
   */
  def splashOuterPx: Double = kind.splashOuterPx

  def dist(o: Body): Double = {
    val dx = x - o.x
    val dy = y - o.y
    Math.sqrt(dx * dx + dy * dy)
  }

  def stepToward(tx: Double, ty: Double): Unit = {
    val dx = tx - x
    val dy = ty - y
    val dist = Math.sqrt(dx * dx + dy * dy)
    if (dist > 0) {
      val stride = Math.min(speed, dist)
      x += dx / dist * stride
      y += dy / dist * stride
    }
  }
}
