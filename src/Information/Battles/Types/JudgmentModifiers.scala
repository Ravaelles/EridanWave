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
    add("TankLine",     Colors.White,         tankLine(battle))
    add("StaticDefense", Colors.MidnightYellow, staticDefenseTax(battle))
    add("Choke",        Colors.MediumOrange,  choke(battle))
    //add("TankLock",     Colors.MediumRed,     tankLock(battle))
    add("Caught",       Colors.BrightGreen,   caught(battle))
    add("Hysteresis",   Colors.MediumViolet,  hysteresis(battle))
    // Retreat-bar scales: rich-army banked resources, and the vulture
    // hold (below). Positive bars (retreat drivers) scale down;
    // negative bars (fight encouragements) and speed multipliers are
    // untouched.
    val richScale = retreatScale(With.self.supplyUsed200, With.self.minerals)
    // A zeroed rich scale stays zero whatever the vulture seam says:
    // skip its enemy scans entirely in that regime.
    val (genericVultureHold, dragoonVultureAggression) =
      if (richScale == 0.0) (false, false) else vultureHoldKinds(battle)
    val vultureScale =
      if (dragoonVultureAggression) dragoonVultureScale
      else if (genericVultureHold) vultureHoldScale
      else 1.0
    // Reaver retreat bonus (owner order 2026-12-28): a loaded,
    // healthy-shield Reaver with no long-range enemy inside
    // fourteen tiles gets the fight side up fifty percent -
    // multiplicative with the scales above, skipped with them
    // when the rich scale zeroes the bars outright.
    val reaverScale =
      if (richScale == 0.0) 1.0
      else {
        val (bonus, pristine) = reaverBonusesApplies(battle)
        if ( ! bonus) 1.0
        else if (pristine) reaverRetreatScale * reaverPristineScale
        else reaverRetreatScale
      }
    // Matchup retreat penalties (RetreatPenalties, one home): the
    // fight evaluation gives up a fraction, which reads back as
    // amplified positive (retreat-driving) bars - PvP early and far
    // from main currently (owner order 2026-12-24).
    val penalty = RetreatPenalties.calculate(
      enemyIsProtoss = With.enemies.exists(_.isProtoss),
      combatUnits = With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
      // Total main read (review fix): ourMain throws on baseless
      // maps (empty minBy every judge step); no main held means
      // never "far from main" (0 tiles), so no distance penalty.
      distToMainTiles = With.geography.mainBaseOrBuilding
        .map(main => battle.us.attackCentroidGround.tile.groundTiles(main.heart.center).toDouble)
        .getOrElse(0.0))
    // Baseless anti-retreat bonus (owner order 2026-12-28): with
    // no base held anywhere there is nowhere to rout to - the
    // army fights until genuinely overwhelmed, so positive
    // retreat bars are dampened hard (zealots retreating out of
    // even duels was the ZealDrag_v_ZealDrag basics trace).
    // Situation read, not a map-kind flag (conventions rule 31,
    // sanctioned baseless retreat limiter): mainBaseOrBuilding
    // is None only when we hold nothing - baseless duel maps, or
    // a wiped-out position with no expansion left.
    val baselessScale = if (With.geography.mainBaseOrBuilding.isEmpty) baselessRetreatScale else 1.0
    val scale = retreatBarScale(richScale, vultureScale, penalty, reaverScale, baselessScale)
    if (scale == 1.0) output
    else output.map(m => if (m.targetDelta > 0) m.copy(targetDelta = m.targetDelta * scale) else m).toSeq
  }

  /** Baseless anti-retreat scale (owner order 2026-12-28):
    * positive retreat bars survive at this fraction while we
    * hold no base anywhere - the army fights until genuinely
    * overwhelmed instead of judgment-retreating out of even
    * trades. */
  val baselessRetreatScale: Double = 0.25

  /** Retreat-bar scale composition (pure numbers for the suite):
    * rich-army dampening times vulture-hold dampening times the
    * reaver retreat-bonus dampening times the baseless
    * anti-retreat dampening times the matchup-penalty
    * amplification (a penalty below 1.0 - the fight evaluation
    * gives up a fraction - amplifies positive retreat bars by
    * its reciprocal; penalties at or above 1.0 do nothing). */
  def retreatBarScale(richScale: Double, vultureScale: Double, penalty: Double, reaverScale: Double = 1.0, baselessScale: Double = 1.0): Double =
    richScale * vultureScale * reaverScale * baselessScale * (if (penalty < 1.0) 1.0 / penalty else 1.0)

  /** Rich-army retreat scale (owner order 2026-12-23): how much
    * positive targetDelta (the retreat-driving bar) survives.
    * 195+ supply with 400+ minerals halves it; 1500+ minerals, or
    * 1000+ with 150+ supply, zeroes it (no retreat at all). */
  def retreatScale(supplyUsed200: Int, minerals: Int): Double =
    if (minerals >= 1500 || (minerals >= 1000 && supplyUsed200 >= 150)) 0.0
    else if (supplyUsed200 >= 195 && minerals >= 400) 0.5
    else 1.0

  /** Rich-army no-retreat lines (owner order 2026-12-25, HaoPan
    * trace: 199 supply and 2000+ minerals, still retreating): at
    * this bank the army outscales the position - NO unit retreats,
    * whatever local verdicts say. Stricter than the scale-zero
    * region above in supply, absolute in effect (seam in
    * FightOrFlee sits above every false decide). */
  val richArmyHoldSupply: Int = 190
  val richArmyHoldMinerals: Int = 1200

  /** Rich-army no-retreat kernel (pure numbers for the suite). */
  def richArmyHoldApplies(supplyUsed200: Int, minerals: Int): Boolean =
    supplyUsed200 >= richArmyHoldSupply && minerals >= richArmyHoldMinerals

  /** Vulture-hold retreat scale (owner order 2026-12-23, Hao Pan
    * trace): against Vultures with no sieged-tank support nearby,
    * a ranged hull that outranges them should hold its ground and
    * trade volleys instead of chaining Fight/Retreat homeward -
    * fight side up forty percent, i.e. retreat bars scaled by this. */
  val vultureHoldScale: Double = 0.6

  /** Swing-ready line for the hold, in weapon-cooldown frames. */
  val vultureHoldCooldown: Int = 8

  /** Health line for the hold: shield wound (or hull damage taken
    * on shieldless hulls) at or below this still holds. */
  val vultureHoldWound: Int = 35

  /** Sieged tanks must stand farther than this (ground tiles) from
    * the holding hull for the hold to apply. */
  val vultureHoldTankGroundTiles: Double = 14.0

  /** A Vulture within this many (edge) tiles makes the hold live. */
  val vultureHoldRangeTiles: Double = 10.0

  /** Vulture-hold predicate (pure numbers for the suite): the
    * swing is nearly ready - at most half the weapon cycle out,
    * floored at the dragoon's eight frames so long-cycle guns
    * (reaver scarabs) hold for the same fraction of their cycle. */
  def vultureHoldApplies(cooldownLeft: Int, cooldownMax: Int, wound: Int, nearestSiegedTankGroundTiles: Double, nearestVultureTiles: Double): Boolean =
    cooldownLeft <= math.max(vultureHoldCooldown, cooldownMax / 2) &&
      wound <= vultureHoldWound &&
      nearestSiegedTankGroundTiles > vultureHoldTankGroundTiles &&
      nearestVultureTiles <= vultureHoldRangeTiles

  /** Outrange read for the hold (pure pixels for the suite): the
    * holding hull must actually shoot from beyond Vulture range -
    * `ranged` alone (over 64px) admitted marines and mutalisks,
    * whom Vultures kite, suppressing the very withdrawal they need.
    * The seam feeds the holder's upgrade-aware range (an upgraded
    * dragoon reaches 192px past the Vulture's 160; class-raw reads
    * 128 and would gate out the very hulls the hold was built for). */
  def outrangesVulture(rangePx: Double): Boolean =
    rangePx > Terran.Vulture.pixelRangeGround

  /** Dragoon-vs-Vulture aggression (owner order 2026-12-28): in
    * PvT the judgment was drastically too cautious against
    * unsupported Vultures (trace f17325-17545: Fight/Retreat/
    * Settle/Fallback flicker while dragoons outranged the
    * harassers) - the generic hold above rarely armed (its
    * cooldown half-cycle and wound line switch it off half the
    * fight). A dragoon holding at least this many shields, with
    * no enemy siege tank (sieged or unsieged) inside fourteen
    * ground tiles and a vulture inside the usual ten, gets the
    * fight side of the retreat evaluation up seventy percent:
    * positive retreat bars survive at 1/1.7. No cooldown term -
    * a healthy dragoon body-blocks and trades through its cycle. */
  val dragoonVultureBonus: Double = 0.7
  val dragoonVultureScale: Double = 1.0 / (1.0 + dragoonVultureBonus)

  /** Shield line for the dragoon aggression, in current shields. */
  val dragoonVultureShieldLine: Int = 10

  /** Dragoon-aggression kernel (pure numbers for the suite).
    * Tank stand-off shares vultureHoldTankGroundTiles (fourteen
    * ground tiles, one home for the line). */
  def dragoonVultureAggressionApplies(isDragoon: Boolean, shields: Int, nearestTankGroundTiles: Double, nearestVultureTiles: Double): Boolean =
    isDragoon &&
      shields >= dragoonVultureShieldLine &&
      nearestTankGroundTiles > vultureHoldTankGroundTiles &&
      nearestVultureTiles <= vultureHoldRangeTiles

  /** Dragoon tank veto (pure numbers for the suite, review fix):
    * a hull that WOULD be aggressive but for a tank inside the
    * stand-off also suppresses the generic hold's scale for the
    * battle - otherwise the veto only demoted 1/1.7 to 0.6 and
    * changed almost nothing. */
  def dragoonVultureTankVetoed(shields: Int, nearestTankGroundTiles: Double, nearestVultureTiles: Double): Boolean =
    shields >= dragoonVultureShieldLine &&
      nearestTankGroundTiles <= vultureHoldTankGroundTiles &&
      nearestVultureTiles <= vultureHoldRangeTiles

  /** Reaver retreat bonus (owner order 2026-12-28): a Reaver at
    * shieldWound fifteen or less with its scarab cycle ready
    * (cooldown zero, scarabs carried) and no enemy inside
    * fourteen tiles whose ground range exceeds five tiles gets
    * the fight side of the retreat evaluation up fifty percent:
    * positive retreat bars survive at 1/1.5. Enemies at five
    * tiles of ground range or less never veto - the Reaver
    * outranges them with scarabs; strictly longer ground ranges
    * (upgraded dragoons at 192px, lurkers, sieged tanks) veto, so
    * the bonus stands down instead of trading into free hits.
    * Exactly-160px weapons (photon cannons, hydralisks, upgraded
    * marines) and unupgraded dragoons (128px) never veto.
    * Soft scale, unlike the hard ReaverHold/ReaverBackline
    * decides in FightOrFlee - those keep their own conditions. */
  val reaverRetreatBonus: Double = 0.5
  val reaverRetreatScale: Double = 1.0 / (1.0 + reaverRetreatBonus)

  /** Shield-wound line for the bonus. */
  val reaverBonusShieldWoundLine: Int = 15

  /** Veto radius around the Reaver, in edge tiles. */
  val reaverBonusRangeTiles: Double = 14.0

  /** Enemy ground-range veto line, in tiles: strictly above
    * five tiles vetoes; five exactly (hydralisk) does not. */
  val reaverBonusVetoRangeTiles: Double = 5.0

  /** Veto-range predicate (pure pixels for the suite): the
    * boundary lives here, not in the distance kernel - 128px
    * (unupgraded dragoon) and 160px (cannon/hydralisk/upgraded
    * marine) never veto; 192px (upgraded dragoon) does. */
  def vetoRangeApplies(rangePx: Double): Boolean =
    rangePx > reaverBonusVetoRangeTiles * 32.0

  /** Reaver-bonus kernel (pure numbers for the suite): the seam
    * pre-filters veto enemies by ground range and feeds the
    * nearest one's edge distance (Infinity when none exists). */
  def reaverRetreatBonusApplies(isReaver: Boolean, shieldWound: Int, cooldownLeft: Int, hasScarabs: Boolean, nearestVetoEnemyTiles: Double): Boolean =
    isReaver && hasScarabs &&
      shieldWound <= reaverBonusShieldWoundLine &&
      cooldownLeft == 0 &&
      nearestVetoEnemyTiles > reaverBonusRangeTiles

  /** Pristine-Reaver stack (owner order 2026-12-30): a Reaver
    * meeting every base-bonus term plus ZERO shield wound earns
    * a further fifteen percent fight-side - positive retreat
    * bars survive at 1/1.5 * 1/1.15 while it stands unwounded. */
  val reaverPristineBonus: Double = 0.15
  val reaverPristineScale: Double = 1.0 / (1.0 + reaverPristineBonus)

  /** Pristine kernel (pure numbers for the suite): the base
    * bonus terms with the shield line tightened to exactly
    * zero wound. */
  def reaverPristineApplies(isReaver: Boolean, shieldWound: Int, cooldownLeft: Int, hasScarabs: Boolean, nearestVetoEnemyTiles: Double): Boolean =
    isReaver && hasScarabs &&
      shieldWound == 0 &&
      cooldownLeft == 0 &&
      nearestVetoEnemyTiles > reaverBonusRangeTiles

  /** Battle seam: (generic vulture hold, dragoon aggression) -
    * any qualifying holder of ours in this battle arms the
    * corresponding retreat-bar scale in apply() above. Guarded
    * on a Terran enemy first so non-TvX battles pay no scans. */
  private def vultureHoldKinds(battle: Battle): (Boolean, Boolean) = {
    if ( ! With.enemies.exists(_.isTerran)) return (false, false)

    // Vultures first (review fix): no vultures, no scans at all.
    // Pools materialized once: as views they re-filtered the
    // whole enemy buffer per holder inside the exists below.
    val vultures = With.units.enemy.view.filter(e => e.alive && Terran.Vulture(e)).toSeq
    if (vultures.isEmpty) return (false, false)

    val siegedTanks = With.units.enemy.view.filter(e => e.alive && Terran.SiegeTankSieged(e)).toSeq
    val tanks = With.units.enemy.view.filter(e => e.alive && e.unitClass.isTank).toSeq

    val holders = battle.us.units.view.flatMap(_.friendly).toSeq

    // Holder pool (review fix M5): GROUND ranged warriors only -
    // the doctrine is a ground duelist trading volleys; flying
    // holders (mutalisk/corsair) must not dampen the battle's
    // retreat bars. (Application stays battle-scoped: that is the
    // PurpleWave judgment shape - modifiers are per-battle.)
    val genericHold = holders.exists(holder =>
      holder.unitClass.isWarrior && ! holder.flying && holder.unitClass.ranged && ! holder.unitClass.isBuilding
        && outrangesVulture(holder.pixelRangeGround) && vultureHoldApplies(
        cooldownLeft = holder.cooldownLeft,
        cooldownMax = holder.cooldownMaxAirGround,
        wound = if (holder.unitClass.maxShields > 0) holder.shieldWound else holder.unitClass.maxTotalHealth - holder.totalHealth,
        nearestSiegedTankGroundTiles = siegedTanks.map(t => t.tile.groundTiles(holder.pixel).toDouble).reduceOption(_ min _).getOrElse(Double.PositiveInfinity),
        nearestVultureTiles = vultures.map(v => holder.pixelDistanceEdge(v) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)))

    // Dragoon aggression pool: dragoons only, shields standing,
    // and no enemy siege tank of either stance inside fourteen
    // ground tiles behind the hull (owner order 2026-12-28).
    val dragoonHolders = holders.filter(Protoss.Dragoon(_))
    def nearestTankTiles(holder: FriendlyUnitInfo): Double =
      tanks.map(t => t.tile.groundTiles(holder.pixel).toDouble).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    def nearestVultureEdgeTiles(holder: FriendlyUnitInfo): Double =
      vultures.map(v => holder.pixelDistanceEdge(v) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    val dragoonAggression = dragoonHolders.exists(holder => dragoonVultureAggressionApplies(
      isDragoon = true,
      shields = holder.shieldPoints,
      nearestTankGroundTiles = nearestTankTiles(holder),
      nearestVultureTiles = nearestVultureEdgeTiles(holder)))

    // Tank veto precedence (review fix): a would-be-aggressive
    // dragoon vetoed by a close tank also suppresses the generic
    // hold's scale for this battle - the veto must mean stand
    // down, not merely demote 1/1.7 to 0.6.
    val dragoonTankVetoed = dragoonHolders.exists(holder => dragoonVultureTankVetoed(
      shields = holder.shieldPoints,
      nearestTankGroundTiles = nearestTankTiles(holder),
      nearestVultureTiles = nearestVultureEdgeTiles(holder)))

    (genericHold && ! dragoonTankVetoed, dragoonAggression)
  }

  /** Reaver-bonus battle seam: (base bonus, pristine stack) for
    * this battle - any Reaver of ours meets the base terms
    * (healthy shields, scarab cycle ready, no long-range enemy
    * inside fourteen edge tiles), and independently any Reaver
    * additionally stands at zero shield wound. Veto pool
    * pre-filtered on ground range above five tiles - the kernels
    * then only judge the nearest one's distance. Battles without
    * a Reaver pay no enemy scan. */
  private def reaverBonusesApplies(battle: Battle): (Boolean, Boolean) = {
    val reavers = battle.us.units.view.flatMap(_.friendly).filter(Protoss.Reaver(_)).toSeq
    if (reavers.isEmpty) (false, false)
    else {
      val vetoEnemies = With.units.enemy.view
        .filter(e => e.alive && e.unitClass.attacksGround && vetoRangeApplies(e.pixelRangeGround))
        .toSeq
      def nearestVeto(reaver: FriendlyUnitInfo): Double =
        vetoEnemies.map(e => reaver.pixelDistanceEdge(e) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val nearestByReaver = reavers.map(reaver => reaver.id -> nearestVeto(reaver)).toMap
      val bonus = reavers.exists(reaver => reaverRetreatBonusApplies(
        isReaver = true,
        shieldWound = reaver.shieldWound,
        cooldownLeft = reaver.cooldownLeft,
        hasScarabs = reaver.scarabs > 0,
        nearestVetoEnemyTiles = nearestByReaver(reaver.id)))
      val pristine = bonus && reavers.exists(reaver => reaverPristineApplies(
        isReaver = true,
        shieldWound = reaver.shieldWound,
        cooldownLeft = reaver.cooldownLeft,
        hasScarabs = reaver.scarabs > 0,
        nearestVetoEnemyTiles = nearestByReaver(reaver.id)))
      (bonus, pristine)
    }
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
      ally.isWorker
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

  /** Tank-line count floor (owner order 2026-12-28): the penalty
    * arms at three or more KNOWN sieged tanks in the local
    * battle - below a line, individual tanks are maneuvered
    * around; at a line, entry is a decision, not an accident. */
  val tankLineMinCount: Int = 3

  /** Tank-line strength tax (owner order 2026-12-28): required
    * local strength rises by this fraction of the judgment
    * scale (targetDelta units) before the pack will trade into
    * a known sieged line - transient entries into tank range
    * followed by immediate retreats bleed hulls without killing
    * anything, so the gate sits on KNOWN positions (tracked
    * battle members, fog-remembered included). */
  val tankLinePenalty: Double = 0.2

  /** Tank-line kernel (pure count for the suite). */
  def tankLineTargetDelta(siegedTankCount: Int): Double =
    if (siegedTankCount >= tankLineMinCount) tankLinePenalty else 0.0

  def tankLine(battle: Battle): Option[JudgmentModifier] = {
    val delta = tankLineTargetDelta(
      battle.enemy.units.count(u => u.alive && Terran.SiegeTankSieged(u)))
    if (delta == 0.0) None else modifyTarget(delta)
  }

  /** Static-defense tax ceiling (owner order 2026-12-29): at or
    * below this global ArmyStrength the tax applies - a weak or
    * even army does not donate hulls chewing defensive buildings
    * it cannot out-trade. */
  val staticDefenseTaxMaxArmyStrength: Double = 135.0

  /** Static-defense proximity band, in tiles (owner order
    * 2026-12-29): the tax arms when a tracked enemy static
    * defense stands this close to our battle centroid. */
  val staticDefenseTaxTiles: Double = 9.0

  /** Static-defense tax (owner order 2026-12-29): required local
    * strength rises by this judgment-scale fraction before the
    * pack trades into defensive buildings while weak - mirrors
    * the tank-line tax shape (flat targetDelta). */
  val staticDefenseTaxPenalty: Double = 0.25

  /** Static-defense tax kernel (pure numbers for the suite). */
  def staticDefenseTaxDelta(armyStrength: Double, nearestStaticTiles: Double): Double =
    if (armyStrength <= staticDefenseTaxMaxArmyStrength && nearestStaticTiles <= staticDefenseTaxTiles)
      staticDefenseTaxPenalty
    else 0.0

  def staticDefenseTax(battle: Battle): Option[JudgmentModifier] = {
    // Pool mirrors the FightOrFlee static-commit sibling (review
    // fix): completed, ground-shooting, still-believed defenses
    // only - warping cannons, anti-air spores and Shield
    // Batteries never tax a ground trade they cannot hurt.
    val nearestStaticTiles = battle.enemy.units.view
      .filter(u => u.alive && u.complete && u.likelyStillThere && u.unitClass.isStaticDefense && u.unitClass.attacksGround)
      .map(u => u.pixelDistanceCenter(battle.us.attackCentroidGround) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    // Reliability-floored vintage (review fix): the display read
    // returns the 600 sentinel against a lone cannon (skim < the
    // reliability floor), which disarmed this tax against exactly
    // the first cannon a weak army meets. Floored reads 100 there
    // and the tax arms.
    val delta = staticDefenseTaxDelta(Information.Battles.Army.strengthReliable, nearestStaticTiles)
    if (delta == 0.0) None else modifyTarget(delta)
  }

  /** Linear interpolation between returnWhenMin (at min) and
    * returnWhenMax (at max), clamped outside - pure numbers. */
  def linearBonus(min: Double, value: Double, max: Double, returnWhenMin: Double, returnWhenMax: Double): Double =
    if (value <= min) returnWhenMin
    else if (value >= max) returnWhenMax
    else returnWhenMin + (returnWhenMax - returnWhenMin) * (value - min) / (max - min)

  /** Choke-crossing penalty (pure numbers for the suite, owner
    * order 2026-12-23): 0.15 base plus narrowness-scaled extra -
    * 0.30 at three tiles wide, 0.15 at five or wider. Against
    * three or more enemy Mutalisks the penalty drops entirely:
    * the march must not slow to choke speed under air harassment. */
  def chokePenalty(widthTiles: Double, enemyMutalisks: Int): Double =
    if (enemyMutalisks >= 3) 0.0
    else 0.15 + linearBonus(min = 3.0, value = widthTiles, max = 5.0, returnWhenMin = 0.15, returnWhenMax = 0.0)

  /** Muta-harass choke drop (pure count for the suite): at three or
    * more enemy Mutalisks the whole choke modifier - penalty term,
    * badness slow and clamp alike - drops; the march must not slow
    * to choke speed under air harassment (review fix: previously
    * only the penalty term dropped while the slow remained). */
  def chokeDroppedUnderMutalisks(enemyMutalisks: Int): Boolean =
    enemyMutalisks >= 3

  // Avoid fighting across chokes/bridges
  def choke(battle: Battle): Option[JudgmentModifier] = {
    if (With.simulation.collisionEnabled) return None
    val pixelUs   = battle.us.attackCentroidGround
    val pixelFoe  = battle.enemy.vanguardGround()
    val edge      = battle.choke
    if (edge.isEmpty)                                                                                     return None
    if (pixelFoe.zone.bases.exists(With.geography.ourBasesAndSettlements.contains))                       return None
    if (pixelFoe.pixelDistance(edge.get.pixelCenter) + edge.get.radiusPixels < battle.us.maxRangeGround)  return None

    // Live-presence pool (review fix M7): unseen-dead mutalisks
    // must not keep dropping the choke modifier.
    val enemyMutalisks = Macro.Facts.MacroFacts.liveEnemies(Zerg.Mutalisk)
    if (chokeDroppedUnderMutalisks(enemyMutalisks))                                                           return None

    val badness   = edge.get.badness(battle.us, pixelUs.zone)
    if (badness <= 1)                                                                                     return None

    val speedMultiplier = 1 - battle.us.combatGroundFraction + battle.us.combatGroundFraction * Maff.nanToOne(1.0 / badness)
    val targetDelta     = battle.us.combatGroundFraction * (Maff.clamp((badness - 1) * 0.0175, 0.0, 0.3) + chokePenalty(edge.get.diameterPixels * Maff.inv32, enemyMutalisks))
    Some(JudgmentModifier(speedMultiplier = speedMultiplier, targetDelta = targetDelta))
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
