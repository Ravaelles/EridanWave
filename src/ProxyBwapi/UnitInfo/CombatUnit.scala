package ProxyBwapi.UnitInfo

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Performance.Cache
import ProxyBwapi.{Damage, Size}
import ProxyBwapi.Players.PlayerInfo
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitTracking.Visibility
import Utilities.{?, LightYear}
import Utilities.Time.Forever

import scala.collection.mutable
import scala.util.Try

/**
  * Shared base type for units which could either be real or simulated
  */
trait CombatUnit {
  def unitInfo: Option[UnitInfo] = Try(asInstanceOf[UnitInfo]).toOption

  def visibility                : Visibility.Value
  def player                    : PlayerInfo
  def unitClass                 : UnitClass
  def pixel                     : Pixel
  def visible                   : Boolean
  def alive                     : Boolean
  def complete                  : Boolean
  def burrowed                  : Boolean
  def cloaked                   : Boolean
  def detected                  : Boolean
  def flying                    : Boolean
  def plagued                   : Boolean
  def ensnared                  : Boolean
  def invincible                : Boolean
  def irradiated                : Boolean
  def lockedDown                : Boolean
  def maelstrommed              : Boolean
  def stasised                  : Boolean
  def stimmed                   : Boolean
  def hitPoints                 : Int
  def shieldPoints              : Int
  def matrixPoints              : Int
  def armorHealth               : Int
  def armorShield               : Int
  def cooldownLeft              : Int
  def loadedUnitCount           : Int
  def angleRadians              : Double
  def speed                     : Double
  def topSpeed                  : Double
  def topSpeedPossible          : Double
  def targetValue               : Double
  def injury                    : Double

  // Wound reads (ported from f/step-a CombatUnit; owner order for the
  // wounded-shuttle survival gate): Atlantis-parity wound fraction
  // over hit points + shields, plus the shield-specific cuts.
  def woundPercent(): Double = injury

  /** Worker read (owner order 2026-12-22): the unit-side spelling of
    * unitClass.isWorker, so call sites read unit.isWorker. */
  @inline final def isWorker: Boolean = unitClass.isWorker

  def shields(): Int = shieldPoints

  /** Shield wound in points: how much of the shield is gone. */
  def shieldWound: Int = unitClass.maxShields - shieldPoints

  /** Shields whole (owner order 2026-12-23, observer forward push). */
  @inline final def shieldHealthy: Boolean = shieldPoints >= unitClass.maxShields

  /** Wound-scaled bonus in the caller's units (tiles at call sites):
    * a whole hull adds lo, a fully wounded hull adds hi, linearly. */
  def woundPercentBonus(low: Double, high: Double): Double =
    Maff.woundBonus(woundPercent(), low, high)

  /** Shield-only wound bonus (owner order 2026-12-27): like
    * woundPercentBonus but scaled by missing SHIELD fraction only
    * (hull damage does not widen shield-based margins). Shieldless
    * classes read the low end. */
  def shieldPercentBonus(low: Double, high: Double): Double =
    Maff.woundBonus(
      if (unitClass.maxShields > 0) shieldWound.toDouble / unitClass.maxShields else 0.0,
      low, high)

  def canMove: Boolean
  def canAttack(other: CombatUnit): Boolean

  @inline final def dead: Boolean = ! alive
  @inline def attacksAgainstAir: Int = attacksAgainstAirCache()
  private val attacksAgainstAirCache = new Cache(() => {
    var output = unitClass.airDamageFactorRaw * unitClass.maxAirHitsRaw
    if (output == 0  && unitClass == Terran.Bunker)   output = loadedUnitCount
    if (output == 0  && unitClass == Protoss.Carrier) output = loadedUnitCount
    output
  })
  @inline def attacksAgainstGround: Int = attacksAgainstGroundCache()
  private val attacksAgainstGroundCache = new Cache(() => {
    var output = unitClass.groundDamageFactorRaw * unitClass.maxGroundHitsRaw
    if (output == 0  && unitClass == Terran.Bunker)   output = loadedUnitCount
    if (output == 0  && unitClass == Protoss.Carrier) output = loadedUnitCount
    if (output == 0  && unitClass == Protoss.Reaver)  output = 1
    output
  })
  @inline final def stimAttackSpeedBonus: Int = ?(stimmed, 2, 1)
  @inline def pixelRangeAir: Double = pixelRangeAirCache()
  private val pixelRangeAirCache = new Cache(() =>
    unitClass.pixelRangeAir +
      ?(unitClass == Terran.Bunker   && player.hasUpgrade(Terran.MarineRange),     32.0, 0.0) +
      ?(unitClass == Terran.Marine   && player.hasUpgrade(Terran.MarineRange),     32.0, 0.0) +
      ?(unitClass == Terran.Goliath  && player.hasUpgrade(Terran.GoliathAirRange), 96.0, 0.0) +
      ?(unitClass == Protoss.Dragoon && player.hasUpgrade(Protoss.DragoonRange),   CombatUnit.singularityRangeBonusPx, 0.0) +
      ?(unitClass == Zerg.Hydralisk  && player.hasUpgrade(Zerg.HydraliskRange),    32.0, 0.0))
  @inline def pixelRangeGround: Double = pixelRangeGroundCache()
  private val pixelRangeGroundCache = new Cache(() =>
    unitClass.pixelRangeGround +
      ?(unitClass == Terran.Bunker   && player.hasUpgrade(Terran.MarineRange),   32.0, 0.0) +
      ?(unitClass == Terran.Marine   && player.hasUpgrade(Terran.MarineRange),   32.0, 0.0) +
      ?(unitClass == Protoss.Dragoon && player.hasUpgrade(Protoss.DragoonRange), CombatUnit.singularityRangeBonusPx, 0.0) +
      ?(unitClass == Zerg.Hydralisk  && player.hasUpgrade(Zerg.HydraliskRange),  32.0, 0.0))
  @inline final def pixelRangeMin: Double = unitClass.groundMinRangeRaw
  @inline final def pixelRangeMax: Double = Math.max(pixelRangeAir, pixelRangeGround)

  @inline final def totalHealth         : Int = hitPoints + shieldPoints + matrixPoints

  /** Hull + shields only (owner order): the flat vitality number -
    * matrix points excluded. (Thresholds currently read shields()/
    * shieldWound; this accessor is for flat-vitality reads.) */
  @inline final def totalHp             : Int = hitPoints + shieldPoints
  @inline final def cooldownMaxAir      : Int = (2 + unitClass.airDamageCooldown)     / stimAttackSpeedBonus // +2 is the RNG
  @inline final def cooldownMaxGround   : Int = (2 + unitClass.groundDamageCooldown)  / stimAttackSpeedBonus // +2 is the RNG
  @inline final def cooldownMaxAirGround: Int = Math.max(?(unitClass.attacksAir, cooldownMaxAir, 0), ?(unitClass.attacksGround, cooldownMaxGround, 0))
  @inline final def effectiveRangePixels: Double = Math.max(pixelRangeMax, unitClass.effectiveRangePixels)

  @inline final def x                     : Int   = pixel.x
  @inline final def y                     : Int   = pixel.y
  @inline final def left                  : Int   = x - unitClass.dimensionLeft
  @inline final def rightInclusive        : Int   = x + unitClass.dimensionRightInclusive
  @inline final def rightExclusive        : Int   = rightInclusive + 1
  @inline final def top                   : Int   = y - unitClass.dimensionUp
  @inline final def bottomInclusive       : Int   = y + unitClass.dimensionDownInclusive
  @inline final def bottomExclusive       : Int   = bottomInclusive + 1
  @inline final def topLeft               : Pixel = Pixel(left, top)
  @inline final def topRightInclusive     : Pixel = Pixel(rightInclusive, top)
  @inline final def topRightExclusive     : Pixel = Pixel(rightExclusive, top)
  @inline final def bottomLeftInclusive   : Pixel = Pixel(left, bottomInclusive)
  @inline final def bottomLeftExclusive   : Pixel = Pixel(left, bottomExclusive)
  @inline final def bottomRightInclusive  : Pixel = Pixel(rightInclusive, bottomInclusive)
  @inline final def bottomRightExclusive  : Pixel = Pixel(rightExclusive, bottomExclusive)

  @inline final def cornersInclusive: Vector[Pixel] = Vector(topLeft, topRightInclusive, bottomLeftInclusive, bottomRightInclusive)

  @inline final def pixelStart                                                                        : Pixel   = Pixel(left, top)
  @inline final def pixelEndExclusive                                                                 : Pixel   = Pixel(rightExclusive, bottomExclusive)
  @inline final def pixelStartAt                  (at: Pixel)                                         : Pixel   = at.subtract(pixel).add(left, top)
  @inline final def pixelEndAtExclusive           (at: Pixel)                                         : Pixel   = at.subtract(pixel).add(rightExclusive, bottomExclusive)
  @inline final def pixelDistanceCenter           (to: Pixel)                                         : Double  = pixel.pixelDistance(to)
  @inline final def pixelDistanceCenter           (other: CombatUnit)                                 : Double  = pixelDistanceCenter(other.pixel)
  @inline final def pixelDistanceShooting         (other: CombatUnit)                                 : Double  = ?(unitClass == Protoss.Reaver && pixel.zone != other.pixel.zone, pixelDistanceTravelling(other.pixel), pixelDistanceEdge(other.pixelStart, other.pixelEndExclusive))
  @inline final def pixelDistanceEdge             (boxStart: Pixel, boxEnd: Pixel)                    : Double  = Maff.broodWarDistanceBox(pixelStart, pixelEndExclusive, boxStart, boxEnd)
  @inline final def pixelDistanceEdge             (destination: Pixel)                                : Double  = Maff.broodWarDistanceBox(pixelStart, pixelEndExclusive, destination, destination)
  @inline final def pixelDistanceEdge             (other: CombatUnit)                                 : Double  = pixelDistanceEdge(other.pixelStart, other.pixelEndExclusive)
  @inline final def pixelDistanceEdge             (other: CombatUnit,              otherAt: Pixel)    : Double  = pixelDistanceEdge(otherAt.subtract(other.unitClass.dimensionLeft, other.unitClass.dimensionUp), otherAt.add(other.unitClass.dimensionRightExclusive, other.unitClass.dimensionDownExclusive))
  @inline final def pixelDistanceEdge             (other: CombatUnit, usAt: Pixel, otherAt: Pixel)    : Double  = Maff.broodWarDistanceBox(usAt.subtract(unitClass.dimensionLeft, unitClass.dimensionUp), usAt.add(unitClass.dimensionRightExclusive, unitClass.dimensionDownExclusive), otherAt.subtract(other.unitClass.dimensionLeft, other.unitClass.dimensionUp), otherAt.add(other.unitClass.dimensionRightExclusive, other.unitClass.dimensionDownExclusive))
  @inline final def pixelDistanceEdgeFrom         (other: CombatUnit, usAt: Pixel)                    : Double  = other.pixelDistanceEdge(this, usAt)
  @inline final def tileDistanceEdge              (other: CombatUnit)                                 : Double  = pixelDistanceEdge(other) * Maff.inv32
  @inline final def canAttackWithBonus            (bonusTiles: Double, target: CombatUnit)            : Boolean = canAttack(target) && (pixelRangeMin <= 0.0 || pixelDistanceEdge(target) > pixelRangeMin) && pixelsToGetInRange(target) <= bonusTiles * 32.0
  @inline final def tileDistanceEdge              (destination: Pixel)                                : Double  = pixelDistanceEdge(destination) * Maff.inv32
  @inline final def pixelDistanceSquared          (other: CombatUnit)                                 : Double  = pixelDistanceSquared(other.pixel)
  @inline final def pixelDistanceSquared          (to: Pixel)                                         : Double  = pixel.pixelDistanceSquared(to)
  @inline final def pixelDistanceSquared          (to: Tile)                                          : Double  = pixel.tile.pixelDistanceSquared(to)
  @inline final def pixelDistanceTravelling       (to: Pixel)                                         : Double  = pixelDistanceTravelling(pixel, to)
  @inline final def pixelDistanceTravelling       (to: Tile)                                          : Double  = pixelDistanceTravelling(pixel, to.center)
  @inline final def pixelDistanceTravelling       (from: Pixel, to: Pixel)                            : Double  = ?(flying, from.pixelDistance(to),               from.walkableTile.groundPixels(to.walkableTile))
  @inline final def pixelDistanceTravelling       (from: Tile,  to: Tile)                             : Double  = ?(flying, from.center.pixelDistance(to.center), from.walkableTile.groundPixels(to.walkableTile))
  @inline final def inRangeToAttack               (target: CombatUnit)                                : Boolean = { val d = pixelDistanceEdge(target); d <= pixelRangeAgainst(target) && (pixelRangeMin <= 0.0 || d > pixelRangeMin) }
  /** Game-native range read (owner order 2026-12-27): BWAPI's own
    * isInWeaponRange - the check the engine itself uses - not our
    * edge-distance reconstruction. Fire decisions that must land
    * exactly at range entry read this one. */
  @inline final def bwapiInWeaponRange            (target: CombatUnit)                                : Boolean =
    unitInfo.exists(u => target.unitInfo.exists(t => u.bwapiUnit.isInWeaponRange(t.bwapiUnit)))
  @inline final def inRangeToAttack               (target: CombatUnit,              targetAt: Pixel)  : Boolean = { val d = pixelDistanceEdge(target, targetAt); d <= pixelRangeAgainst(target) && (pixelRangeMin <= 0.0 || d > pixelRangeMin) }
  @inline final def inRangeToAttack               (target: CombatUnit, from: Pixel, targetAt: Pixel)  : Boolean = { val d = pixelDistanceEdge(target, from, targetAt); d <= pixelRangeAgainst(target) && (pixelRangeMin <= 0.0 || d > pixelRangeMin) }
  @inline final def inRangeToAttackFrom           (target: CombatUnit, from: Pixel)                   : Boolean = pixelDistanceEdgeFrom(target, from) <= pixelRangeAgainst(target) && (pixelRangeMin <= 0.0 || pixelDistanceEdgeFrom(target, from) > pixelRangeMin)
  @inline final def pixelsToGetInRange            (target: CombatUnit)                                : Double  = ?(canAttack(target), pixelDistanceEdge(target)             - pixelRangeAgainst(target), LightYear())
  @inline final def pixelsToGetInRange            (target: CombatUnit,              targetAt: Pixel)  : Double  = ?(canAttack(target), pixelDistanceEdge(target, targetAt)   - pixelRangeAgainst(target), LightYear())
  @inline final def pixelsToGetInRangeFrom        (target: CombatUnit, from: Pixel)                   : Double  = ?(canAttack(target), pixelDistanceEdgeFrom(target, from)   - pixelRangeAgainst(target), LightYear())
  @inline final def pixelsToGetInRangeTraveling   (target: CombatUnit)                                : Double  = Math.max(pixelsToGetInRange(target), ?( ! canAttack(target) || flying || inRangeToAttack(target), 0, pixelDistanceTravelling(target.pixel) - pixelRangeAgainst(target) - unitClass.dimensionMin - target.unitClass.dimensionMin))
  @inline final def framesToTravelTo              (destination: Pixel)                                : Int     = framesToTravelPixels(pixelDistanceTravelling(destination))
  @inline final def framesToTravelTo              (destination: Tile)                                 : Int     = framesToTravelTo(destination.center)
  @inline final def framesToTravelPixels          (pixels: Double)                                    : Int     = (if (pixels <= 0.0) 0 else if (canMove) Math.max(0, Math.ceil(pixels / topSpeedPossible).toInt) else Forever()) + ?(burrowed || unitClass == Terran.SiegeTankSieged, 24, 0)
  @inline final def framesToTurnTo                (radiansTo: Double)                                 : Double  = unitClass.framesToTurn(Maff.normalizePiToPi(Maff.radiansTo(angleRadians, radiansTo)))
  @inline final def framesToTurnTo                (pixelTo: Pixel)                                    : Double  = framesToTurnTo(pixel.radiansTo(pixelTo))
  @inline final def framesToTurnFrom              (pixelTo: Pixel)                                    : Double  = framesToTurnTo(pixelTo.radiansTo(pixel))
  @inline final def framesToTurnTo                (other: CombatUnit)                                 : Double  = framesToTurnTo(other.pixel)
  @inline final def framesToTurnFrom              (other: CombatUnit)                                 : Double  = framesToTurnFrom(other.pixel)
  @inline final def framesToStopRightNow                                                              : Double  = ?(unitClass.isFlyer || unitClass.floats, Maff.clamp(Maff.nanToZero(unitClass.accelerationFrames * speed / topSpeed), 0.0, unitClass.accelerationFrames), 0.0)
  @inline final def framesToAccelerate                                                                : Double  = Maff.clamp(Maff.nanToZero(unitClass.accelerationFrames * (topSpeed - speed) / topSpeed), 0, unitClass.accelerationFrames)
  @inline final def framesToGetInRange            (enemy: CombatUnit)                                 : Int     = ?(canAttack(enemy), framesToTravelPixels(pixelsToGetInRange(enemy)),          Forever())
  @inline final def framesToGetInRange            (enemy: CombatUnit, enemyAt: Pixel)                 : Int     = ?(canAttack(enemy), framesToTravelPixels(pixelsToGetInRange(enemy, enemyAt)), Forever())
  @inline final def framesBeforeAttacking         (enemy: CombatUnit)                                 : Int     = framesBeforeAttacking(enemy, enemy.pixel)
  @inline final def framesBeforeAttacking         (enemy: CombatUnit, at: Pixel)                      : Int     = ?(canAttack(enemy),  Math.max(cooldownLeft, framesToGetInRange(enemy)), Forever())
  @inline final def attacksAgainst                (enemy: CombatUnit)                                 : Int     = ?(enemy.flying, attacksAgainstAir, attacksAgainstGround)
  @inline final def cooldownMaxAgainst            (enemy: CombatUnit)                                 : Int     = ?(enemy.flying, cooldownMaxAir, cooldownMaxGround)
  @inline final def pixelRangeAgainst             (enemy: CombatUnit)                                 : Double  = ?(enemy.flying, pixelRangeAir,  pixelRangeGround)
  @inline final def damageMultiplierAgainst(enemy: CombatUnit): Double = {
    val damageType = damageTypeAgainst(enemy)
    val enemySize = enemy.unitClass.size
    if (enemySize == Size.Large) damageType.damageAgainstLarge
    else if (enemySize == Size.Medium) damageType.damageAgainstMedium
    else damageType.damageAgainstSmall
  }
  @inline final def dpfOnNextHitAgainst           (enemy: CombatUnit)                                 : Double  = ?(unitClass.suicides, damageOnNextHitAgainst(enemy), Math.max(0.0, Maff.nanToZero(damageOnNextHitAgainst(enemy).toDouble / cooldownMaxAgainst(enemy))))
  @inline final def damageTypeAgainst             (enemy: CombatUnit)                                 : Damage.Type = ?(enemy.flying, unitClass.airDamageType, unitClass.groundDamageType)

  @inline final def guaranteedToHit(enemy: CombatUnit, from: Option[Pixel] = None, to: Option[Pixel] = None): Boolean = {
    flying || enemy.flying || ! unitClass.affectedByDarkSwarm || from.getOrElse(pixel).tile.altitude >= to.getOrElse(enemy.pixel).tile.altitude
  }
  @inline final def hitChanceAgainst(enemy: CombatUnit, from: Option[Pixel] = None, to: Option[Pixel] = None): Double = {
    ?(guaranteedToHit(enemy, from, to), 1.0, 0.47)
  }
  @inline final def damageUpgradeLevel  : Int = unitClass.damageUpgradeType.map(player.getUpgradeLevel).getOrElse(0)
  @inline final def damageOnHitGround   : Int = damageOnHitGroundCache()
  @inline final def damageOnHitAir      : Int = damageOnHitAirCache()
  private val damageOnHitGroundCache  = new Cache(() => unitClass.effectiveGroundDamage  + (if (unitClass == Protoss.Reaver) bwapi.WeaponType.Scarab.damageBonus else unitClass.groundDamageBonusRaw) * damageUpgradeLevel)
  private val damageOnHitAirCache     = new Cache(() => unitClass.effectiveAirDamage     + unitClass.airDamageBonusRaw     * damageUpgradeLevel)
  @inline final def damageOnHitBeforeShieldsArmorAndDamageType(enemy: CombatUnit): Int = ?(enemy.flying, damageOnHitAir, damageOnHitGround)
  @inline final def damageVolleyAgainst(enemy: CombatUnit, from: Option[Pixel] = None, to: Option[Pixel] = None): DamageVolley =
    DamageVolley(
      damageOnHitBeforeShieldsArmorAndDamageType(enemy), attacksAgainst(enemy),
      enemy.armorHealth, enemy.armorShield, damageMultiplierAgainst(enemy), hitChanceAgainst(enemy, from, to),
      if (enemy.flying) unitClass.airWeaponRaw else if (unitClass == Protoss.Reaver) bwapi.WeaponType.Scarab else unitClass.groundWeaponRaw)

  @inline final def damageOnNextHitAgainst(enemy: CombatUnit, shields: Option[Int] = None, from: Option[Pixel] = None, to: Option[Pixel] = None): Int =
    Math.round(damageVolleyAgainst(enemy, from, to)(shields.getOrElse(enemy.shieldPoints).toDouble).total).toInt

  @inline final def isOurs     : Boolean = player.isUs
  @inline final def isNeutral  : Boolean = player.isNeutral
  @inline final def isFriendly : Boolean = player.isAlly || isOurs
  @inline final def isEnemy    : Boolean = player.isEnemy
  @inline final def isEnemyOf (otherUnit: UnitInfo): Boolean = (isFriendly && otherUnit.isEnemy)    || (isEnemy && otherUnit.isFriendly)
  @inline final def isAllyOf  (otherUnit: UnitInfo): Boolean = (isFriendly && otherUnit.isFriendly) || (isEnemy && otherUnit.isEnemy)

  ////////////
  // Damage //
  ////////////

  case class DamageSource(source: CombatUnit, onFrame: Int, committed: Boolean, guaranteed: Boolean, volley: DamageVolley, bulletId: Option[Int]) {
    def damageTotal: Double = volley(shieldPoints).total
    override def toString: String = f"$damageTotal from $source in ${With.framesUntil(onFrame)} frames ${if(guaranteed) "(Guaranteed)" else if (committed) "(Committed)" else ""}"
  }
  val damageQueue = new mutable.ArrayBuffer[DamageSource]()
  def damageQueueSnapshot: Vector[DamageSource] = damageQueue.synchronized(damageQueue.toVector)
  def addDamage(source: CombatUnit, inFrames: Int, committed: Boolean, automaticallyGuaranteed: Boolean, volley: Option[DamageVolley] = None, bulletId: Option[Int] = None): Unit = damageQueue.synchronized {
    // Separate projectiles, the current attack animation, and the next predicted attack.
    val damagePrevious = damageQueue.find(d => d.source == source && d.bulletId == bulletId && d.committed == committed)
    val damageVolley = volley.getOrElse(source.damageVolleyAgainst(this))
    val damageNew = DamageSource(
      source      = source,
      onFrame     = With.frame + Math.max(0, inFrames),
      committed   = committed,
      guaranteed  = automaticallyGuaranteed || (committed && damageVolley.hitChance > .9),
      volley      = damageVolley,
      bulletId    = bulletId)
    damagePrevious.foreach(damageQueue.-=)
    val insertIndex = damageQueue.indexWhere(_.onFrame > damageNew.onFrame)
    ?(insertIndex >= 0, damageQueue.insert(insertIndex, damageNew), damageQueue += damageNew)
  }
  def addFutureAttack(source: CombatUnit): Unit = {
    addDamage(
      source,
      source.framesToConnectDamage(this),
      committed = false,
      automaticallyGuaranteed = false)
  }
  def framesToLaunchAttack(target: CombatUnit): Int = {
    Maff.vmax(unitInfo.map(_.remainingOccupationFrames).getOrElse(0), cooldownLeft, framesToGetInRange(target))
  }
  def framesToConnectDamage(target: CombatUnit): Int = {
    // All of the math below here is approximate.
    // - Melee units without bullets (seem to) deal damage instantly
    // - Ranged units with instant-speed bullets (seem to) deal damage at the end of their attack animation
    // - Ranged units with projectile bullets deal damage after the bullet has arrived, and bullet travel time varies on bullet type/distance
    // As long as we don't overestimate the amount of damage actually done, and prefer underestimating time before attacks, we'll be okay.
    framesToLaunchAttack(target) + expectedProjectileFrames(target)
  }
  def expectedProjectileFrames(target: CombatUnit): Int = {
    // At no point have I attempted to figure out bullet duration as a function of target distance
    unitClass.expectedProjectileFrames
  }
  def removeDamage(source: CombatUnit): Unit = damageQueue.synchronized {
    val toRemove = damageQueue.view.filter(d => d.source == source && ! d.committed).toVector
    damageQueue --= toRemove
  }
  def clearDamage(): Unit = damageQueue.synchronized {
    damageQueue.clear()
  }
  // Measure whether a unit is doomed, counting only guaranteed sources of damage
  def doomed            : Boolean = doomFrameAbsolute < Forever()
  def doomedInFrames    : Int     = doomFrameAbsolute - With.frame
  def doomFrameAbsolute : Int     = {
    val queuedDamage = damageQueueSnapshot
    var damageRequired = hitPoints.toDouble + matrixPoints
    var shieldsRemaining = shieldPoints.toDouble
    var i = 0
    var frame = 0
    while (damageRequired > 0 && i < queuedDamage.size) {
      val next: DamageSource = queuedDamage(i)
      if (next.guaranteed) {
        val damage = next.volley(shieldsRemaining)
        shieldsRemaining -= damage.shields
        damageRequired -= damage.health
        frame = next.onFrame
        if (damageRequired <= 0) return frame
      }
      i += 1
    }
    Forever()
  }
  // Measure whether a unit is doomed, counting damage that has a chance to miss
  def likelyDoomed            : Boolean = likelyDoomFrameAbsolute < Forever()
  def likelyDoomedInFrames    : Int     = likelyDoomFrameAbsolute - With.frame
  def likelyDoomFrameAbsolute : Int     = {
    val queuedDamage = damageQueueSnapshot
    var damageRequired = hitPoints.toDouble + matrixPoints
    var shieldsRemaining = shieldPoints.toDouble
    var i = 0
    var frame = 0
    while (damageRequired > 0 && i < queuedDamage.size) {
      val next: DamageSource = queuedDamage(i)
      val damage = next.volley(shieldsRemaining)
      shieldsRemaining -= damage.shields
      damageRequired -= damage.health
      frame = next.onFrame
      if (damageRequired <= 0) return frame
      i += 1
    }
    Forever()
  }

  protected def _calculateInjury: Double = Maff.nanToZero((unitClass.maxTotalHealth - totalHealth).toDouble / unitClass.maxTotalHealth)
}

object CombatUnit {

  /** Singularity Charge range bonus, in pixels (single home):
    * the dragoon-range additions in the caches above and the
    * melee-leash no-Singularity discount both derive from it. */
  val singularityRangeBonusPx: Double = 64.0

  /** Critically wounded hull (owner order, wounded-shuttle survival):
    * shields nearly gone by both measures - at most 30 shield points
    * left AND at least 40 points of shield wound. Pure numbers for
    * the suite; the seam reads shields()/shieldWound off the unit. */
  def criticallyWounded(shields: Int, shieldWound: Int): Boolean =
    shields <= 30 && shieldWound >= 40

  /** Skip-pickup ceiling (owner order 2026-12-23): both hulls at
    * most this many shield points wounded. */
  val pickupSkipMaxShieldWound: Int = 9

  /** Skip-pickup recency window, in frames: neither hull attacked
    * within this span counts as safe. */
  val pickupSkipRecentFrames: Int = 60

  /** Shield-whole pair, unattacked lately: skip loading the
    * Reaver (pure numbers for the suite; the seam reads
    * shieldWound and lastUnderAttackLessThanAgo off both units).
    * A scarab already in flight at the reaver still loads - the
    * hop-dodge needs the ride before impact damage registers. */
  def skipsReaverPickup(
    reaverShieldWound: Int,
    shuttleShieldWound: Int,
    reaverAttackedRecently: Boolean,
    shuttleAttackedRecently: Boolean,
    reaverTargetedByScarab: Boolean): Boolean =
    reaverShieldWound <= pickupSkipMaxShieldWound &&
    shuttleShieldWound <= pickupSkipMaxShieldWound &&
    ! reaverAttackedRecently &&
    ! shuttleAttackedRecently &&
    ! reaverTargetedByScarab

  /** Reservation lapse (pure flags for the suite): a held pickup
    * reservation releases only off-mission - explicit drop-mission
    * assignments are orders and keep their passenger. */
  def lapsesReservation(skipsPickup: Boolean, missionAssigned: Boolean): Boolean =
    skipsPickup && ! missionAssigned

  /** Can this enemy already hit us, counting `extraTiles` of bonus
    * reach past its gun (pure pixels for the suite): the enemy's
    * distance-to-get-in-range fits inside the bonus band. */
  def canHitWithin(pixelsToGetInRange: Double, extraTiles: Double): Boolean =
    pixelsToGetInRange <= extraTiles * 32

  /** Vulture-only formation ban (owner order 2026-12-30,
    * Iron Bot trace: dragoons dressed to slots against pure
    * vulture packs instead of fighting them): land combat
    * enemies inside thirteen tiles are Vultures and nothing
    * else (Spider Mines never count either way), and the
    * hull's local combat eval holds at least 0.4. */
  val vultureFormationBanRadiusTiles: Double = 13.0
  val vultureFormationBanMinCombatEval: Double = 0.4

  /** Ban release line (review fix): once latched, the ban holds
    * until the local eval falls below this - the 0.4/0.3 band
    * keeps station reads from flapping slot<->terminus on
    * eval jitter at the edge. */
  val vultureFormationBanReleaseEval: Double = 0.3

  /** Formation-ban kernel (pure numbers for the suite): at
    * least one vulture inside the radius, zero other land
    * combat units (static defense counts as other) inside it,
    * eval at or past the enter floor - or, while latched, at
    * or past the release line. */
  def onlyVulturesNearbyApplies(combatEval: Double, vulturesInRadius: Int, otherLandCombatInRadius: Int, latched: Boolean): Boolean =
    vulturesInRadius >= 1 && otherLandCombatInRadius == 0 &&
      (if (latched) combatEval >= vultureFormationBanReleaseEval
       else combatEval >= vultureFormationBanMinCombatEval)
}
