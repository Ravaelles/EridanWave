package Information.Battles.Types

import Debugging.Visualizations.Colors
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Basic.Gather
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?
import Utilities.Time.{Minutes, Seconds}
import Utilities.UnitFilters.{IsAny, IsTank, IsWorker}
import bwapi.Color

import scala.collection.mutable.ArrayBuffer

object JudgmentModifiers {

  def apply(battle: Battle): Seq[JudgmentModifier] = {
    val output = new ArrayBuffer[JudgmentModifier]
    def add(name: String, color: Color, modifier: Option[JudgmentModifier]): Unit = {
      modifier
        .filter(m =>
              ! m.targetDelta.isNaN
          &&  ! m.speedMultiplier.isNaN
          &&  (
                  Math.abs(m.targetDelta)         > 0.0001
              ||  Math.abs(m.speedMultiplier - 1) > 0.0001))
        .foreach(m => {
            m.name = name
            m.color = color
            output += m })
    }
    add("Proximity",    Colors.NeonRed,       proximity(battle))
    //add("Gatherers",    Colors.MediumBlue,    gatherers(battle))
    add("HiddenTanks",  Colors.MediumIndigo,  hiddenTanks(battle))
    add("Choke",        Colors.MediumOrange,  choke(battle))
    add("TankChoke",    Colors.MediumRed,     tankChoke(battle))
    add("ChokeNear",    Colors.MediumOrange,  chokeProximity(battle))
    //add("TankLock",     Colors.MediumRed,     tankLock(battle))
    add("Caught",       Colors.BrightGreen,   caught(battle))
    add("Hysteresis",   Colors.MediumViolet,  hysteresis(battle))
    add("StaticDefense", Colors.DeepOrange,   staticDefense(battle))
    add("FewZealots",    Colors.MediumTeal,    fewZealotsVsLings(battle))
    add("ZealotSwarm",   Colors.BrightYellow,  zealotsVsLings(battle))
    add("UmsDuel",       Colors.BrightRed,     umsDuel())
    output
  }

  private def modifyTarget  (value: Double): Option[JudgmentModifier] = Some(JudgmentModifier(targetDelta     = value))
  private def multiplySpeed (value: Double): Option[JudgmentModifier] = Some(JudgmentModifier(speedMultiplier = value))

  private def value       (units: Iterable[UnitInfo])                           : Double = units.view.map(_.subjectiveValue).sum
  private def value       (units: Iterable[UnitInfo], test: UnitInfo => Boolean): Double = value(units.view.filter(test))
  private def valueRatio  (units: Iterable[UnitInfo], test: UnitInfo => Boolean): Double = value(units, test) / Math.max(1, value(units))

  // Prefer fighting
  //  when close to home,
  //  especially against ranged units
  //  especially if pushed into our main/natural
  //    because we will run out of room to retreat
  //    and because workers or buildings will be endangered if we don't
  def proximity(battle: Battle): Option[JudgmentModifier] = {
    val enemyRange      = battle.enemy.meanAttackerRange
    val deltaMin        = -0.4 * Maff.clamp(With.frame.toDouble / Minutes(10)(), 0.5, 1.0)
    val deltaMax        = 0.05
    val proximity       = With.scouting.proximity(battle.enemy.attackCentroidGround)
    val proximityMult   = (proximity * 2 - 1)
    val rangeMult       = Maff.clamp(enemyRange / (32 * 6.0), 0.0, 2.0)
    val targetDeltaRaw  = -0.3 * proximityMult * rangeMult
    val targetDelta     = Maff.clamp(targetDeltaRaw, deltaMin, deltaMax)
    modifyTarget(targetDelta)
  }

  // Prefer fighting
  //   when our gatherers are endangered
  //    because they are very fragile
  //    and if they die we will probably lose the game
  def gatherers(battle: Battle): Option[JudgmentModifier] = {
    val workersImperiled = battle.us.units.count(ally =>
      ally.unitClass.isWorker
      && ally.visibleToOpponents
      && ally.friendly.exists(_.agent.toGather.exists(g =>
        g.base.exists(_.owner.isUs) // Don't assist distance miners
        && g.pixelDistanceEdge(ally) <= Gather.defenseRadiusPixels
        && ally.matchups.threats.exists(t => t.pixelDistanceEdge(g) - t.pixelRangeAgainst(ally) <= Gather.defenseRadiusPixels))))
    val workersTotal = With.units.countOurs(IsWorker)
    val workersRatio = Maff.nanToZero(workersImperiled.toDouble / workersTotal)
    modifyTarget( - workersRatio / 2.0)
  }

  // Avoid fighting
  //   into an enemy base that is likely to have reinforcements
  //   especially if those reinforcements are siege tanks
  //     because their existence is highly probable
  //     and if we attacked in error once, we will likely keep doing it
  //     and thus systematically bleed units
  def hiddenTanks(battle: Battle): Option[JudgmentModifier] = {
    if (With.enemies.forall(e => ! e.isTerran || ! e.hasTech(Terran.SiegeMode))) return None

    val tanks           = battle.enemy.units.count(u => IsTank(u) && u.base.exists(_.owner.isEnemy) && ! u.visible)
    if (tanks == 0) return None

    val valueUs         = value(battle.us.attackers)
    val valueUsGround   = value(battle.us.attackers, ! _.flying)
    val ratioUsGround   = Maff.nanToZero(valueUsGround / valueUs)
    val score           = Maff.clamp(ratioUsGround * tanks * 0.1, 0.0, 0.4)
    multiplySpeed(1 - score)
  }

  // Avoid fighting across chokes/bridges
  def choke(battle: Battle): Option[JudgmentModifier] = {
    if (With.simulation.collisionEnabled) return None

    val pixelUs   = battle.us.attackCentroidGround
    val pixelFoe  = battle.enemy.vanguardGround()
    val edge      = battle.choke
    if (edge.isEmpty)                                                                                     return None
    if (pixelFoe.zone.bases.exists(With.geography.ourBasesAndSettlements.contains))                       return None
    if (pixelFoe.pixelDistance(edge.get.pixelCenter) + edge.get.radiusPixels < battle.us.maxRangeGround)  return None

    val badness   = edge.get.badness(battle.us, pixelUs.zone)
    if (badness <= 1)                                                                                     return None

    val speedMultiplier = 1 - battle.us.combatGroundFraction + battle.us.combatGroundFraction * Maff.nanToOne(1.0 / badness)
    val targetDelta     = battle.us.combatGroundFraction * Maff.clamp((badness - 1) * 0.0175, 0.0, 0.3)
    Some(JudgmentModifier(speedMultiplier = speedMultiplier, targetDelta = targetDelta))
  }

  // Avoid walking into a choke mouth under strength: our centroid
  // inside five tiles of the lane fights the verdict bar hiked - lanes
  // funnel volleys and wall-offs, so a push that is not clearly stronger
  // holds the line instead of feeding it. Verdict-only like the tank
  // bar, so it stays on regardless of the collision sim. Any matchup:
  // the mouth, not the covering guns, owns these frames.
  def chokeProximity(battle: Battle): Option[JudgmentModifier] = {
    val chokeDistTiles = battle.choke
      .map(edge => battle.us.attackCentroidGround.pixelDistance(edge.pixelCenter) / 32.0)
      .getOrElse(Double.PositiveInfinity)
    if ( ! ChokeProximityPenalty.shouldPenalize(chokeDistTiles)) return None

    modifyTarget(ChokeProximityPenalty.penaltyDelta)
  }

  // Avoid pushing a choke covered by siege tanks: our centroid inside
  // eight tiles of the lane with sieged guns inside twenty fights the
  // verdict bar hiked - shells across a lane are the number one army
  // killer. Unlike the choke modifier this is verdict-only, so it stays
  // on regardless of the collision sim.
  def tankChoke(battle: Battle): Option[JudgmentModifier] = {
    if ( ! With.enemies.exists(_.isTerran)) return None
    val tanks = battle.enemy.units.filter(e => e.alive && Terran.SiegeTankSieged(e))
    if (tanks.isEmpty) return None

    val centroid = battle.us.attackCentroidGround
    val tankDistTiles = tanks.view
      .map(_.pixelDistanceCenter(centroid) / 32.0)
      .reduceOption(_ min _)
      .getOrElse(Double.PositiveInfinity)
    val chokeDistTiles = battle.choke
      .map(edge => centroid.pixelDistance(edge.pixelCenter) / 32.0)
      .getOrElse(Double.PositiveInfinity)
    if ( ! TankChokePenalty.shouldPenalize(tankDistTiles, chokeDistTiles)) return None

    modifyTarget(TankChokePenalty.penaltyDelta)
  }

  // Prefer fighting tanks when we are already in range to attack them, or vice versa
  def tankLock(battle: Battle): Option[JudgmentModifier] = {
    if ( ! With.enemies.exists(_.isTerran))                   return None
    if ( ! battle.enemy.units.exists(Terran.SiegeTankSieged)) return None

    val inTankRangeRatio  = valueRatio(battle.us.attackers, _.matchups.inTankRange)
    val tankInRangeRatio  = valueRatio(battle.us.attackers, _.matchups.targetsInRange.exists(Terran.SiegeTankSieged))
    val inRankRangeScore  = inTankRangeRatio * 1/3d
    val tankInRangeScore  = tankInRangeRatio * 2/3d
    val score             = -0.5 * (inRankRangeScore + tankInRangeScore)
    modifyTarget(score)
  }

  // Prefer fighting when caught by fast units
  private val catcher = IsAny(Zerg.Zergling, Terran.Vulture, Zerg.Mutalisk)
  def caught(battle: Battle): Option[JudgmentModifier] = {
    if ( ! battle.us.attackers.exists(_.matchups.engagedUpon)) return None

    val catcherRatio  = valueRatio(battle.enemy.attackers, catcher)
    val caughtRatio   = valueRatio(battle.us.attackers, u => ! u.flying && u.matchups.threatDeepest.exists(t => catcher(t) && t.pixelsToGetInRange(u) < 160 && t.topSpeed > 1.05 * u.topSpeed))
    val score         = -0.5 * Math.max(0, (1 - battle.us.vanguardGround().proximity) * Math.sqrt(Maff.nanToZero(catcherRatio * caughtRatio)))
    modifyTarget(score)
  }

  // Avoid disengaging
  //   from a fight we have already committed to
  //   especially if it is a large battle
  //     because leaving a battle is costly
  //     and if it's a large battle, our reinforcements won't make up
  //       for the units we lose in the retreat
  // Avoid engaging
  //   in a fight we have not yet committed to
  //   until conditions look advantageous
  //     because surprise is on the enemy's side
  //     and because patience will tend to let us gather more force to fight
  //
  def hysteresis(battle: Battle): Option[JudgmentModifier] = {
    modifyTarget(Maff.weightedMean(battle.us.warriorsCasters.flatMap(_.friendly.map(hysteresis))))
  }

  // Static defense (Photon Cannons, Sunken Colonies, Missile Turrets) must be
  // sieged, not traded against: count the enemy up to 40% stronger, scaled by
  // the defense's share of enemy value, so local fights engage only when
  // sure of winning them. A covered static - 2+ armed defenders within 8
  // tiles - counts double: charging a screened Cannon line is how
  // armies evaporate, so the judgment must price the screen, not the brick.
  def staticDefense(battle: Battle): Option[JudgmentModifier] = {
    val enemies = battle.enemy.units
    val base = value(enemies, _.unitClass.isStaticDefense)
    if (base <= 0) return None

    val guarded = value(enemies.view.filter(d =>
      d.unitClass.isStaticDefense && isGuarded(countGuards(d, enemies))))
    modifyTarget(0.2 * guardedValue(base, guarded) / Math.max(1, value(enemies)))
  }

  /** A screened static counts double (owner order, PvZ grind): chewing
    * into guarded sunken lines donated the game, so the judgment prices
    * the screen, not the brick - a fully screened static line reads
    * forty percent on top (0.2 on its doubled value). */
  val guardBonus: Double = 1.0

  /** Defenders this close, in tiles, screen a static defense. */
  val guardRadiusTiles: Double = 8.0

  /** Armed defenders that make a static screened. */
  val minGuards: Int = 2

  /** A screened static counts its value plus the guard bonus share. */
  def guardedValue(baseValue: Double, guardedValue: Double): Double =
    baseValue + guardBonus * guardedValue

  /** Enough armed defenders nearby to screen the static. */
  def isGuarded(guardCount: Int): Boolean =
    guardCount >= minGuards

  private def countGuards(building: UnitInfo, enemies: Iterable[UnitInfo]): Int =
    enemies.count(e =>
      e.id != building.id
      && e.unitClass.isWarrior
      && e.canAttack
      && e.tileDistanceEdge(building) < guardRadiusTiles)
  /** UMS duel bar (owner order, UMS timeouts): fight unless five
    * percent down. Micro maps are joined duels, never judged before
    * contact - ladder cautions stand down below, this bar replaces
    * them. Non-UMS games never see it. */
  val umsDuelMargin: Double = 0.05

  def umsDuel(umsMode: Boolean = With.umsMode): Option[JudgmentModifier] =
    if ( ! umsMode) None else modifyTarget(-umsDuelMargin)

  // A handful of Zealots must not brawl Zerglings: few melee bodies get
  // surrounded and trade horribly, so count our strength a quarter lower
  // until the sixth Zealot stands. Skipped once ranged warriors carry it.
  // Ladder wisdom only: UMS duels fight at the UMS bar instead.
  val fewZealotsCount: Int = 6
  val fewZealotsPenalty: Double = 0.25
  def fewZealotsVsLings(battle: Battle, umsMode: Boolean = With.umsMode): Option[JudgmentModifier] = {
    if (umsMode) return None

    if ( ! battle.enemy.units.exists(Zerg.Zergling)) return None
    if (battle.us.units.count(Protoss.Zealot) >= fewZealotsCount) return None
    if (battle.us.units.count(_.unitClass.isWarrior) > fewZealotsCount) return None

    modifyTarget(fewZealotsPenalty)
  }

  /** Pure zealot-vs-ling fights demand a 10% safety margin: lings surround
    * and trade up on even numbers, so require a clearly better position
    * before committing. Only when both sides field nothing else that
    * fights (spectators like Overlords do not count). */
  val zealotsVsLingsMargin: Double = 0.10

  def zealotsVsLings(battle: Battle): Option[JudgmentModifier] =
    zealotsVsLings(battle.us.units, battle.enemy.units)

  def zealotsVsLings(oursAll: Seq[UnitInfo], foesAll: Seq[UnitInfo], umsMode: Boolean = With.umsMode): Option[JudgmentModifier] = {
    if (umsMode) return None

    val ours = oursAll.view.filter(_.unitClass.isWarrior)
    val foes = foesAll.view.filter(_.unitClass.isWarrior)
    if (ours.isEmpty || foes.isEmpty) return None
    if ( ! ours.forall(u => Protoss.Zealot(u))) return None
    if ( ! foes.forall(u => Zerg.Zergling(u))) return None

    modifyTarget(zealotsVsLingsMargin)
  }
  private case class Motivation(var amount: Double = 0, var weight: Double = 0)
  def hysteresis(unit: FriendlyUnitInfo): (Double, Double) = {
    var amount       =   0.0
    val fighting     =   unit.matchups.engaged
    val speed        =   Math.max(unit.topSpeed, 0.1)
    val entanglement =   Maff.clamp01(unit.matchups.pixelsEntangled / speed / Math.min(unit.matchups.framesToLive, Seconds(5)()))
    val recentEngage =   Math.max(0, 1 - unit.hysteresis.decisionFrames.toDouble / Seconds(10)())
    val incomingShot =   Maff.fromBoolean(unit.damageQueueSnapshot.exists(_.committed))
    val paidPrice    =   Math.max(0, 1 - incomingShot * Math.max(0, With.framesSince(unit.lastFrameTakingDamage).toDouble / Seconds(5)()))
    val stickiness   =   recentEngage * paidPrice
    val staticThreat =   Maff.fromBoolean(unit.matchups.threatDeepest.exists(t => t.unitClass.isBuilding || Terran.SiegeTankSieged(t) || (t.canSiege && With.framesSince(t.lastSeen) > 24)))
    val obscurity    =   unit.presumptiveTarget.filter(_.isEnemyOf(unit)).map(target => Math.min(1, With.framesSince(target.lastSeen).toDouble / Seconds(60)())).getOrElse(0d)
    val patience     =   1 - Maff.clamp01(unit.hysteresis.bloodlustFrames.toDouble / Seconds(15)())
    val displacement =   Math.max(0, Maff.clamp01(Math.abs(unit.matchups.pixelsToTargetRange.flatMap(distance => unit.squad.map(_.meanAttackerTargetDistance - distance)).getOrElse(0d)) / speed / Seconds(15)()) - 0.333)
    val tankLock     =   Maff.or0(Maff.or0(.333, unit.matchups.inTankRange) + Maff.or0(0.666, unit.matchups.inRangeOfTank), With.enemies.exists(_.isTerran))

    if (fighting) {
      amount  -= .25  * entanglement
      amount  -= .15  * stickiness
      amount  -= .25  * tankLock
    } else {
      amount  += .10  * staticThreat
      amount  += .03  * obscurity
      amount  += .10  * patience
      amount  += .10  * displacement
    }
    if (With.frame < 0) {
      With.logger.debug(f"$fighting $speed $entanglement $stickiness $staticThreat $obscurity $patience $displacement $tankLock")
    }
    (amount, unit.subjectiveValue * ?(fighting, 5, 1))
  }

  /*
  Hysteresis ideas:
  [x] STALL when last decision was flee
  [x] STALL vs static D or siegeable tanks
  [x] STALL vs invisible units
  [x] STALL when bloodthirst is low
  [~] STALL when pace is high
  [x] STALL when reinforcements are approaching
  [x] COMMIT when last decision was fight
  [x] COMMIT when deep in enemy range, especially if we're slow
  - COMMIT when enemy is in range, especially if units are juicy (reavers, tanks, workers, static D)
  - COMMIT when across a bridge
  - COMMIT when enemies are disabled
   */
}

