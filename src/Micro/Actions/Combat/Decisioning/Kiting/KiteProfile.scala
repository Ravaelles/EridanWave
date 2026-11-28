package Micro.Actions.Combat.Decisioning.Kiting

import Lifecycle.With
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Kite profile (owner order: one duel, one tuning surface): every number
 * the kite verdicts read, in one place. The base trait holds only what
 * crosses duels - wound reading, shields, economy and shared geometry.
 * Dragoon-only knobs live in DragoonDuel, blade-only knobs in
 * ZealotDuel; specialists override per-duel values, never shared ones.
 * Shared verdicts live in KiteEngine and take the narrowest profile
 * that owns their knobs - the same question never gets reimplemented
 * per duel.
 *
 * Duplicates the audit merged (same value, one knob now): the loaded
 * window (was kiteCooldownFrames + seriousCooldown), the contact hold
 * (was contactKiteCooldown + steadyCooldownFrames), the imminence band
 * (was plantCooldownFrames + hideAwayCooldown), the cooling kite (was
 * mildCooldown + pvpCoolingKiteCooldown), the sturdy hull (was
 * steadyHullHp + volleyHoldHp), the near-dead step (was fleeFirstTiles
 * + nearDeadOffsetTiles) and the pack band (was leashTiles +
 * kiteCommitTiles + vanguardHoldTiles). Near-misses stay split on
 * purpose: kiteContactTiles 2.6 vs holdContactTiles 2.7 and the 60/61/65
 * wound cluster are load-bearing until a batch says otherwise.
 *
 * Knobs stay public vars (Atlantis style): the tuning strategy assigns
 * them directly by name on the specialist it tunes.
 */
trait KiteProfile {

  // Wound reading, in total HP (shields + hull): how hurt the hull is,
  // whatever duel it fights. Duel ladders keep their own bars below.
  var seriousWoundHp: Int = 65
  var criticalWoundHp: Int = 25

  // Shield reading, in shield points: cross-unit, read by dragoons and
  // by the steady-ground hold alike.
  var freshShieldWound: Int = 14
  var zergShieldWound: Int = 8

  // Economy bar, in minerals.
  var richBankMinerals: Int = 1000

  // Shared geometry, in tiles: contact bands, chase and pack shape.
  var enemyMarginTiles: Double = 1.8
  var chaseTiles: Double = 7.0
  var packBandTiles: Double = 6.0
  var maxOffsetTiles: Double = 1.4
  var kiteEdgeTiles: Double = 0.7
  var steadyHoldFrames: Int = 8

  def isSeriouslyWounded(totalHealth: Int): Boolean = KiteEngine.isSeriouslyWounded(this, totalHealth)
  def isCriticallyWounded(totalHealth: Int): Boolean = KiteEngine.isCriticallyWounded(this, totalHealth)
  def woundOffsetTiles(injury01: Double): Double = KiteEngine.woundOffsetTiles(this, injury01)
  def skipKiting(minerals: Int): Boolean = KiteEngine.skipKiting(this, minerals)
  def holdsTheEdge(distTiles: Double, rangeTiles: Double): Boolean = KiteEngine.holdsTheEdge(this, distTiles, rangeTiles)
  def holdsForPack(isMelee: Boolean, hasPack: Boolean, nearestMateTiles: Double, nearestFoeTiles: Double): Boolean =
    KiteEngine.holdsForPack(this, isMelee, hasPack, nearestMateTiles, nearestFoeTiles)
  def shouldRefreshHeading(lastFrame: Int, frame: Int): Boolean = KiteEngine.shouldRefreshHeading(this, lastFrame, frame)
  def exemptFromVolley(totalHealth: Int): Boolean = KiteEngine.exemptFromVolley(this, totalHealth)
}

/**
 * Dragoon duel (owner order): every knob only dragoons read lives here -
 * wound ladders, volley holds, contact flight, plant discipline and the
 * near-dead step. Blades never consult this trait.
 */
trait DragoonDuel extends KiteProfile {

  // Dragoon wound bars, in total HP.
  var kiteVsRangedHp: Int = 61
  var sturdyHullHp: Int = 80
  var contactHp: Int = 55

  // Dragoon cooldown bars, in frames.
  var loadedCooldownFrames: Int = 10
  var criticalCooldown: Int = 4
  var mildCooldown: Int = 18
  var contactCooldownFrames: Int = 15
  var imminentVolleyFrames: Int = 6
  var volleyHoldCooldown: Int = 20

  // Dragoon radii, in tiles.
  var kiteContactTiles: Double = 2.6
  var holdContactTiles: Double = 2.7
  var contactRadiusTiles: Double = 2.0
  var nearDeadTiles: Double = 2.8
  var meleeEscapeTiles: Double = 1.0

  // Dragoon near-dead bar, in shield points.
  var nearDeadShields: Int = 5

  def holdsForVolley(cooldownLeft: Int): Boolean = KiteEngine.holdsForVolley(this, cooldownLeft)
  def shouldKite(shieldWound: Int, meleeNearby: Boolean): Boolean = KiteEngine.shouldKite(this, shieldWound, meleeNearby)
  def kitesWhileCooling(pvp: Boolean, cooldownLeft: Int, enemyPressing: Boolean): Boolean = KiteEngine.kitesWhileCooling(this, pvp, cooldownLeft, enemyPressing)
  def shouldRetreatRanged(totalHealth: Int, cooldownLeft: Int, enemyInMargin: Boolean, hasMeleeNearby: Boolean): Boolean =
    KiteEngine.shouldRetreatRanged(this, totalHealth, cooldownLeft, enemyInMargin, hasMeleeNearby)
  def mustFleeContact(cooldownLeft: Int, meleeContact: Boolean, totalHealth: Int): Boolean = KiteEngine.mustFleeContact(this, cooldownLeft, meleeContact, totalHealth)
  def mustHideFromTemplar(cooldownLeft: Int, templarNear: Boolean): Boolean = KiteEngine.mustHideFromTemplar(this, cooldownLeft, templarNear)
  def holdsFire(cooldownLeft: Int, hitPoints: Int, enemyClose: Boolean): Boolean = KiteEngine.holdsFire(this, cooldownLeft, hitPoints, enemyClose)
  def holdsVolley(cooldownLeft: Int, totalHealth: Int): Boolean = KiteEngine.holdsVolley(this, cooldownLeft, totalHealth)
  def isNearDead(shieldPoints: Int, maxShields: Int): Boolean = KiteEngine.isNearDead(this, shieldPoints, maxShields)
  def shouldPlant(cooldownLeft: Int, hasHittable: Boolean, shieldPoints: Int, maxShields: Int, hasMeleeNearby: Boolean): Boolean =
    KiteEngine.shouldPlant(this, cooldownLeft, hasHittable, shieldPoints, maxShields, hasMeleeNearby)
  def shouldFleeNearDead(shieldPoints: Int, maxShields: Int, enemyInMargin: Boolean, hasMeleeNearby: Boolean): Boolean =
    KiteEngine.shouldFleeNearDead(this, shieldPoints, maxShields, enemyInMargin, hasMeleeNearby)
  def holdsShot(totalHealth: Int, nearestMeleeTiles: Double): Boolean = KiteEngine.holdsShot(this, totalHealth, nearestMeleeTiles)
  def fleesFirst(totalHealth: Int, nearestMeleeTiles: Double): Boolean = KiteEngine.fleesFirst(this, totalHealth, nearestMeleeTiles)
  def plantsFromEdge(totalHealth: Int, nearestMeleeTiles: Double, atEdge: Boolean): Boolean = KiteEngine.plantsFromEdge(this, totalHealth, nearestMeleeTiles, atEdge)
}

/**
 * Zealot duel (owner order): every knob only blades read lives here.
 * Guns never consult this trait.
 */
trait ZealotDuel extends KiteProfile {

  // Blade bars, in HP.
  var bladeHoldHp: Int = 60
  var woundHp: Int = 60

  // Blade bars, in frames.
  var bladeHoldCooldown: Int = 14
  var calmFrames: Int = 40
  var calmHp: Int = 41

  // Blade radii, in tiles.
  var packMateTiles: Double = 2.0
  var packKiteTiles: Double = 1.0

  def holdsMeleeGround(totalHealth: Int, cooldownLeft: Int): Boolean = KiteEngine.holdsMeleeGround(this, totalHealth, cooldownLeft)
  def shouldRetreatMelee(totalHp: Int, coolingDown: Boolean, hasSlowLingNearby: Boolean, hasSpeedlingNearby: Boolean, packIntact: Boolean, outnumberedByZealots: Boolean, attackingMelee: Boolean): Boolean =
    KiteEngine.shouldRetreatMelee(this, totalHp, coolingDown, hasSlowLingNearby, hasSpeedlingNearby, packIntact, outnumberedByZealots, attackingMelee)
  def holdsWhenCalm(framesSinceDamage: Int, totalHp: Int): Boolean = KiteEngine.holdsWhenCalm(this, framesSinceDamage, totalHp)
}

/**
 * Duel specialists (owner order: dragoons vs zealots, vs dragoons and vs
 * mixed packs each get their own): values start identical to the proven
 * defaults, so selecting per matchup changes nothing until a batch
 * retunes one duel. A new matchup is a new singleton here, never a new
 * branch in the behavior.
 */
object KiteProfiles {

  /** Duel-neutral defaults: the proven numbers, shared until split. */
  case object Default extends KiteProfile

  /** Dragoon mirror: volley holds win even duels. */
  case object DragoonVsDragoons extends DragoonDuel

  /** Dragoon vs blades: contact rules dominate. */
  case object DragoonVsZealots extends DragoonDuel

  /** Dragoon vs mixed packs: the middle ground. */
  case object DragoonVsMixed extends DragoonDuel

  /** Dragoon vs the swarm: the classic ladder owns it. */
  case object DragoonVsZerg extends DragoonDuel

  /** Blades vs Protoss: brawl, never kite like ranged. */
  case object ZealotVsProtoss extends ZealotDuel

  /** Blades vs the swarm: yield only to surrounding lings. */
  case object ZealotVsZerg extends ZealotDuel

  /**
   * Duel picker (thin game seam): dragoons read their matchup, blades
   * read theirs. Mixed Protoss packs (zealots and dragoons together)
   * get the middle profile - neither the mirror holds nor the blade
   * chase own it alone.
   */
  def forDuel(isDragoon: Boolean, foeZealots: Boolean, foeDragoons: Boolean, foeZerg: Boolean): KiteProfile =
    if (isDragoon && foeZerg && ! foeZealots && ! foeDragoons) DragoonVsZerg
    else if (isDragoon && foeZealots && ! foeDragoons) DragoonVsZealots
    else if (isDragoon && foeDragoons && ! foeZealots) DragoonVsDragoons
    else if (isDragoon) DragoonVsMixed
    else if (foeZerg && ! foeZealots && ! foeDragoons) ZealotVsZerg
    else ZealotVsProtoss

  /** Per-hull picker: the behavior reads the foe mix once per frame. */
  def forUnit(unit: FriendlyUnitInfo): KiteProfile = {
    val foes = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
    forDuel(
      Protoss.Dragoon(unit),
      foes.exists(Protoss.Zealot),
      foes.exists(Protoss.Dragoon),
      foes.exists(_.unitClass.isZerg))
  }

  /**
   * Typed downcasts (total functions): dragoon verdicts need a
   * DragoonDuel, blade verdicts a ZealotDuel. Kinds agree by
   * construction - the behavior only asks for its own kind - and the
   * fallback carries identical values today, so it can never change
   * behavior, only keep the types honest.
   */
  def asDragoon(profile: KiteProfile): DragoonDuel = profile match {
    case d: DragoonDuel => d
    case _              => DragoonVsMixed
  }

  def asZealot(profile: KiteProfile): ZealotDuel = profile match {
    case z: ZealotDuel => z
    case _             => ZealotVsProtoss
  }
}
