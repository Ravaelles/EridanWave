package Micro.Targeting

import Lifecycle.With
import Information.Battles.Prediction.Simulation.Simulacrum
import Mathematics.Maff
import ProxyBwapi.Size
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{CombatUnit, FriendlyUnitInfo, UnitInfo}
import Utilities.?
import Utilities.UnitFilters.IsAny

object TargetScoring {
  /**
   * Damage multiplier by target size (2 = large, 1 = medium, anything else
   * small). Split out for unit tests: the size codes are easy to mix up.
   */
  def damageForSize(
    flying        : Boolean,
    sizeCode      : Int,
    airLarge      : Double, airMedium   : Double, airSmall      : Double,
    groundLarge   : Double, groundMedium: Double, groundSmall   : Double): Double = {
    if (flying) {
      if (sizeCode == 2) airLarge else if (sizeCode == 1) airMedium else airSmall
    } else {
      if (sizeCode == 2) groundLarge else if (sizeCode == 1) groundMedium else groundSmall
    }
  }

  final class SimulationScoring(attacker: Simulacrum) {
    private[this] val attackerPixel              = attacker.pixel
    private[this] val attackerX                  = attackerPixel.x
    private[this] val attackerY                  = attackerPixel.y
    private[this] val attackerPixelRangeAir      = attacker.pixelRangeAir
    private[this] val attackerPixelRangeGround   = attacker.pixelRangeGround
    private[this] val attackerDimensionMin       = attacker.unitDimensionMin
    private[this] val attackerCooldownPixelCost  = 0.5 * attacker.cooldownLeft * attacker.topSpeed
    private[this] val attackerFlying             = attacker.flying
    private[this] val attackerAffectedDarkSwarm  = attacker.affectedByDarkSwarm
    private[this] val attackerAltitude           = attacker.altitude
    private[this] val damageAirLarge             = attacker.damageAirLarge
    private[this] val damageAirMedium            = attacker.damageAirMedium
    private[this] val damageAirSmall             = attacker.damageAirSmall
    private[this] val damageGroundLarge          = attacker.damageGroundLarge
    private[this] val damageGroundMedium         = attacker.damageGroundMedium
    private[this] val damageGroundSmall          = attacker.damageGroundSmall

    @inline def apply(target: Simulacrum): Double = {
      val targetPixel = target.pixel
      val targetFlying = target.flying
      val targetSizeCode = target.unitSizeCode
      val damageMultiplier =
        TargetScoring.damageForSize(
          targetFlying, targetSizeCode,
          damageAirLarge, damageAirMedium, damageAirSmall,
          damageGroundLarge, damageGroundMedium, damageGroundSmall)
      fastScore(
        targetValue = target.targetValue,
        injury      = target.injury,
        pixelDistance        = Maff.broodWarDistance(attackerX, attackerY, targetPixel.x, targetPixel.y),
        pixelRange           = if (targetFlying) attackerPixelRangeAir else attackerPixelRangeGround,
        attackerDimensionMin = attackerDimensionMin,
        targetDimensionMin   = target.unitDimensionMin,
        cooldownPixelCost    = attackerCooldownPixelCost,
        damageMultiplier     = damageMultiplier,
        guaranteedToHit      = attackerFlying || targetFlying || attackerAffectedDarkSwarm || attackerAltitude >= target.altitude)
    }
  }

  @inline private def pixelCost(attacker: CombatUnit, target: CombatUnit): Double = {
    pixelCost(
      pixelDistance        = attacker.pixelDistanceCenter(target),
      pixelRange           = attacker.pixelRangeAgainst(target),
      attackerDimensionMin = attacker.unitClass.dimensionMin,
      targetDimensionMin   = target.unitClass.dimensionMin,
      cooldownPixelCost    = 0.5 * attacker.cooldownLeft * attacker.topSpeed)
  }

  @inline private def pixelCost(
    pixelDistance: Double,
    pixelRange: Double,
    attackerDimensionMin: Int,
    targetDimensionMin: Int,
    cooldownPixelCost: Double): Double = {
    Math.max(0,
          pixelDistance
      -   pixelRange
      -   attackerDimensionMin
      -   targetDimensionMin
      -   cooldownPixelCost)
  }

  /**
   * Injury weight, in tiles of reach: how many tiles of extra distance
   * a fully wounded target is worth over a fresh one beside the gun.
   * Ladder holds at 4.0 (a moving ball picks nearest and spreads);
   * UMS duels finish at 8.0 (a dying target anywhere in gun reach
   * outranks a fresh adjacent one, so the line finishes instead of
   * spreading over regenerating shields). Owner order, tuned against
   * UMS flips, never by feel - the 1Drag_v_4Zeal grind donated three
   * games spreading volleys across four zealots. Split per matchup:
   * ladder keeps its caution, only micro duels finish.
   */
  val ladderInjuryWeightTiles: Double = 4.0
  val umsInjuryWeightTiles: Double = 8.0

  def injuryWeightTiles: Double =
    if (With.umsMode) umsInjuryWeightTiles else ladderInjuryWeightTiles

  @inline private[Targeting] def attackValue(targetValue: Double, injury: Double, pixelCost: Double, efficacy: Double, injuryWeight: Double = injuryWeightTiles): Double = {
    val value = targetValue + injuryWeight * injury
    ?(value > 0, efficacy, 1.0) * value - Maff.inv32 * pixelCost
  }
  @inline private def hitChance(guaranteedToHit: Boolean): Double = {
    ?(guaranteedToHit, 1.0, 0.47)
  }
  @inline private def damageMultiplier(
    targetSize: Size.Type,
    damageAgainstLarge: Double,
    damageAgainstMedium: Double,
    damageAgainstSmall: Double): Double = {
    if (targetSize == Size.Large) damageAgainstLarge
    else if (targetSize == Size.Medium) damageAgainstMedium
    else damageAgainstSmall
  }
  @inline private def fastScore(
    targetValue: Double,
    injury: Double,
    pixelDistance: Double,
    pixelRange: Double,
    attackerDimensionMin: Int,
    targetDimensionMin: Int,
    cooldownPixelCost: Double,
    damageMultiplier: Double,
    guaranteedToHit: Boolean): Double = {
    attackValue(
      targetValue = targetValue,
      injury      = injury,
      pixelCost   = pixelCost(
        pixelDistance        = pixelDistance,
        pixelRange           = pixelRange,
        attackerDimensionMin = attackerDimensionMin,
        targetDimensionMin   = targetDimensionMin,
        cooldownPixelCost    = cooldownPixelCost),
      efficacy    = damageMultiplier * hitChance(guaranteedToHit))
  }

  /**
    * Scores the value of an (attacker, target) pair. Uses a fast formula, for use in combat sim.
    * Scores are denominated in tiles.
    */
  @inline def fast(attacker: CombatUnit, target: CombatUnit): Double = {
    val damageType = attacker.damageTypeAgainst(target)
    fastScore(
      targetValue = target.targetValue,
      injury      = target.injury,
      pixelDistance        = attacker.pixelDistanceCenter(target),
      pixelRange           = attacker.pixelRangeAgainst(target),
      attackerDimensionMin = attacker.unitClass.dimensionMin,
      targetDimensionMin   = target.unitClass.dimensionMin,
      cooldownPixelCost    = 0.5 * attacker.cooldownLeft * attacker.topSpeed,
      damageMultiplier     = damageMultiplier(
        target.unitClass.size,
        damageType.damageAgainstLarge,
        damageType.damageAgainstMedium,
        damageType.damageAgainstSmall),
      guaranteedToHit      = attacker.guaranteedToHit(target))
  }

  @inline def fast(attacker: Simulacrum, target: Simulacrum): Double = {
    forSimulation(attacker)(target)
  }

  @inline def forSimulation(attacker: Simulacrum): SimulationScoring = new SimulationScoring(attacker)

  /**
    * Scores the value of an (attacker, target) pair. Uses a slow formula which accounts for more factors.
    * Scores are denominated in tiles.
    */
  @inline def slow(attacker: FriendlyUnitInfo, target: UnitInfo): Double = {
    val splashEfficacy = mult(
      Math.max(1.0, 0.5 * target.tile.adjacent9.iterator.map(_.units.count(u => attacker.canAttack(u) && u.isEnemy)).sum),
      attacker.isAny(Terran.SiegeTankSieged, Protoss.Archon, Protoss.Reaver, Zerg.Lurker))

    // Contextual bonuses need the live unit table, so they stay on the game
    // thread; targetValue itself is read by the combat-sim thread too.
    val contextualValue = loneLingLurePenalty(target) + detectorBonus(target)
    val attackValue = this.attackValue(
      targetValue = target.targetValue + contextualValue,
      injury      = ?(target.doomed, 0.0, target.injury),
      pixelCost   = pixelCost(attacker, target),
      efficacy    = splashEfficacy * attacker.hitChanceAgainst(target) * attacker.damageMultiplierAgainst(target))

    val active      = target.canAttack
    val passive     = ! target.unitClass.attacksOrCastsOrDetectsOrTransports
    val inCombat    = attacker.team.exists(_.engagedUpon) || target.team.exists(_.engagingOn)
    val actionMatch = (inCombat && active) || ( ! inCombat && passive)
    val combatValue = combatBonus * ?(actionMatch, 1, -1)

    // Contain doctrine: a warrior-less Reaver breaks statics, not miners.
    val warriorInRange = attacker.matchups.targetsInRange.exists(_.unitClass.isWarrior)
    val containValue = ReaverContainTarget.bonus(
      Protoss.Reaver(attacker), warriorInRange, target.unitClass.isStaticDefense)

    var meleeSpreadBonus = 8.0
    if (attacker.unitClass.melee) {
      val otherAttackers  = Math.max(0, target.targetedByRecentlyMelee.size - 1)
      val surfaceArea     = target.unitClass.perimeter
      val surfaceTaken    = attacker.unitClass.dimensionMax * otherAttackers
      val surfaceRatio    = surfaceTaken.toDouble / surfaceArea
      if (otherAttackers > 1 && surfaceRatio >= 0.25) {
        meleeSpreadBonus = Math.max(0, meleeSpreadBonus - 1.0 * otherAttackers)
      }
    }

    val catchBonus = add(12.0, target.caught || target.caughtBy(attacker))

    val threatCost = ?(Protoss.Carrier(attacker), target.tile, attacker.pixelToFireAtSimple(target).tile).enemiesAttacking(attacker).length match {
      case 0 => 0.0
      case 1 => 1.0
      case _ => 3.0
    }

    (attackValue + combatValue + containValue + meleeSpreadBonus + catchBonus) * splashEfficacy - threatCost
  }

  /**
    * Measures the value of targeting a unit, in isolation
    * The unit of value is tiles, as in, how far would we extend ourselves to attack this unit?
    */
  private lazy val baseValue = 1.0 / Protoss.Dragoon.subjectiveValueOverHealth
  private lazy val cloakyMatcher = IsAny(Zerg.Lurker, Protoss.Arbiter, Protoss.DarkTemplar)
  private val combatBonus = 12.0
  def apply(target: UnitInfo): Double = {
    var output = 4.0 * baseValue * target.unitClass.subjectiveValueOverHealth

    output += add(10.0, target.matrixPoints == 0)

    // Immobility bonus
    output += add(4.0, target.constructing)
    output += add(6.0, target.gathering)

    // Creep Colony urgency: a morphing colony reports its destination type
    // (Sunken/Spore), so match those too; constructing is worker-only.
    val colonyLike = Zerg.CreepColony(target) ||
      (target.morphing && (Zerg.SunkenColony(target) || Zerg.SporeColony(target)))
    output += creepColonyBonus(colonyLike, target.morphing)

    if (target.unitClass.attacksOrCastsOrDetectsOrTransports && ! Zerg.Overlord(target)) {
      // Combat bonus; granted by default to aid simulation, but removed selectively
      output += combatBonus

      // Protect our fliers
      // Disabled because use of presumptiveTarget() was causing NPEs in the combat sim thread, though we did seem to have a solution for this prior to introducing presumptiveTarget
      //output += add(2.0, target.presumptiveTarget.exists(t => t.isEnemyOf(target) && t.flying && t.attacksAgainstGround > 0))

      // Goose chase penalties
      output += add(2.0, ! target.canMove)
      output += add(6.0, ! target.canMove || ?(target.isOurs, target.visibleToOpponents, target.visible))
      output += add(6.0, ! target.canMove || target.likelyStillThere)
    }

    // Doom penalties
    output += add(2.0, ! target.likelyDoomed)
    output += add(2.0, ! target.doomed)

    // Cloaked bonus: Target cloaked units before they escape detection
    // modified because it needs performant player-agnosticism for simulation
    //output += add(8.0, target.cloaked && target.detected && ! With.units.existsEnemy(Protoss.Arbiter))
    output += add(8.0, Protoss.DarkTemplar(target))

    // Burrow bonus: Target burrowed units while scan is active
    // Disabled because it needs performant player-agnosticism for simulation
    //output += add(8.0, (target.burrowed && With.units.existsOurs(Terran.SpellScannerSweep)))

    // Lone-ling and detector bonuses live in slow()/loneLingLurePenalty:
    // target values are also read by the combat-sim thread, where the live
    // unit table is unsafe. Keeping this function unit-local keeps sim
    // resets race-free.

    // Alternative repair value
    output = Math.max(output, target.orderTarget.filter(target.repairing && ! _.repairing).map(2.5 + _.targetValue).getOrElse(0.0))

    output
  }

  /** Lone-ling lure: a single Zergling far from our buildings with enemy
    * buildings to hit is bait, not a target. Sink it below buildings and
    * fighters; alone it still wins and gets killed. Game-thread only: it
    * reads the live unit table, which the combat-sim thread must not touch.
    */
  private def loneLingLurePenalty(target: UnitInfo): Double = {
    if ( ! Zerg.Zergling(target)) return 0.0

    loneLingScatteredOnMapLurePenalty(
      isLing = true,
      packNear = With.units.enemy.exists(e => e != target && Zerg.Zergling(e) && e.tileDistanceEdge(target) < loneLingPackTiles),
      farFromHome = Maff.min(With.units.ours.view.filter(_.unitClass.isBuilding).map(_.tileDistanceEdge(target))).getOrElse(Double.PositiveInfinity) > loneLingHomeTiles,
      betterTargets = With.units.enemy.exists(_.unitClass.isBuilding))
  }

  /** Detector bonus: target cloaked makers before they escape detection. */
  private def detectorBonus(target: UnitInfo): Double = add(6.0,
    ?(
      target.isEnemy,
      With.units.existsOurs(cloakyMatcher),
      With.units.existsEnemy(cloakyMatcher))
    && aidsDetection(target))

  def aidsDetection(target: UnitInfo): Boolean = {
    var output = false
    output ||= target.unitClass.isDetector
    output ||= Terran.Comsat(target)
    output ||= Terran.Academy(target)           && ! With.units.existsEnemy(Terran.Comsat, Terran.ScienceVessel, Terran.ScienceFacility)
    output ||= Terran.EngineeringBay(target)    && ! With.units.existsEnemy(Terran.Comsat, Terran.ScienceVessel, Terran.ScienceFacility, Terran.MissileTurret)
    output ||= Protoss.RoboticsFacility(target) && ! With.units.existsEnemy(Protoss.Observer)
    output ||= Protoss.Forge(target)            && ! With.units.existsEnemy(Protoss.Observer, Protoss.Observatory, Protoss.PhotonCannon)
    output ||= Zerg.CreepColony(target)         && With.units.existsEverEnemy(Zerg.SporeColony, Zerg.EvolutionChamber)
    output
  }

  @inline private def add(value: => Double, predicate: Boolean): Double = {
    ?(predicate, value, 0.0)
  }
  @inline private def mult(value: => Double, predicate: Boolean): Double = {
    ?(predicate, value, 1.0)
  }

  /**
   * Creep Colony urgency (Atlantis Targ_CB_CreepC/C5d tiers): a morphing
   * colony is seconds from a Sunken and ranks near fighters (combatBonus
   * is 12); an idle colony still outranks ordinary buildings. Pure
   * numbers for the suite; the game seam passes colony/morphing flags.
   */
  def creepColonyBonus(isCreepColony: Boolean, morphing: Boolean): Double =
    if (isCreepColony && morphing) 14.0 else if (isCreepColony) 8.0 else 0.0

  /** Pack radius that still counts Zerglings as company, in tiles. */
  val loneLingPackTiles: Double = 8.0

  /** Past this distance from our nearest building a lone Ling is bait, in tiles. */
  val loneLingHomeTiles: Double = 20.0

  /**
   * Lone-ling lure veto (pure numbers for the suite): a solitary Zergling
   * far from home while enemy buildings stand is never selected - veto
   * depth beats any distance penalty a far building can take, and the
   * picker takes the max with no positivity floor, so a truly alone
   * Ling still gets killed instead of idling the army.
   */
  def loneLingScatteredOnMapLurePenalty(isLing: Boolean, packNear: Boolean, farFromHome: Boolean, betterTargets: Boolean): Double =
    if (isLing && ! packNear && farFromHome && betterTargets) -10000.0 else 0.0
}
