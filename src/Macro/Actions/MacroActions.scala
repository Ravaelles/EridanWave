package Macro.Actions

import Information.Geography.Types.Base
import Lifecycle.With
import Macro.Actions.Rounding.Rounding
import Macro.Facts.MacroCounting
import Macro.Requests._
import Mathematics.Maff
import Placement.Access.PlaceLabels._
import Placement.Access.{PlaceLabels, PlacementQuery}
import Placement.FoundationSources
import ProxyBwapi.Buildable
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.Techs.Tech
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.Upgrades.Upgrade
import Utilities.?
import Utilities.UnitFilters.{IsWorker, UnitFilter}

trait MacroActions extends MacroCounting {

  def status(text: Any): Unit = With.blackboard.status.set(With.blackboard.status() :+ ?(text == null, "", text.toString))
  def status(predicate: Boolean, text: => Any): Unit = if (predicate) status(text)

  def recordRequestedBases(): Unit = {
    val max = Maff.max(With.scheduler.requests.view.map(_.request).filter(_.unit.exists(_.isTier1TownHall)).map(_.quantity)).getOrElse(0)
    status(max > 0, f"${max}base")
  }

  def attack(value: Boolean = true) : Unit = if (value) With.blackboard.wantToAttack.set(true)
  def harass(value: Boolean = true) : Unit = if (value) With.blackboard.wantToHarass.set(true)
  def allIn (value: Boolean = true) : Unit = if (value) { With.blackboard.yoloing.set(true); attack() }
  def considerAttacking()           : Unit = if (confidenceAttacking11 > 0) attack()

  def aggression(value: Double): Unit = {
    With.blackboard.aggressionRatio.set(value)
  }

  def scout(scoutCount: Int = 1): Unit = {
    With.blackboard.maximumScouts.set(Math.max(With.blackboard.maximumScouts(), scoutCount))
  }
  def scoutOn(unitMatcher: UnitFilter, quantity: Int = 1, scouts: Int = 1): Unit = if (With.units.ours.count(unitMatcher) >= quantity)  scout(scouts)
  def scoutAt(minimumSupply200: Int,                      scouts: Int = 1): Unit = if (supplyUsed200 >= minimumSupply200)               scout(scouts)

  def gasWorkerFloor  (value: Int): Unit = With.blackboard.gasWorkerFloor   .set(value)
  def gasWorkerCeiling(value: Int): Unit = With.blackboard.gasWorkerCeiling .set(value)
  def gasLimitFloor   (value: Int): Unit = With.blackboard.gasLimitFloor    .set(value)
  def gasLimitCeiling (value: Int): Unit = With.blackboard.gasLimitCeiling  .set(value)

  def get(item: RequestBuildable): Unit = With.scheduler.request(this, item)
  def get(units: UnitClass*)                                              : Unit = units.foreach(get(1, _))
  def get(unit: UnitClass, placementQuery: PlacementQuery)                : Unit = get(1, unit, placementQuery)
  def get(unit: UnitClass, base: Base)                                    : Unit = get(1, unit, base)
  def get(quantity: Int, unit: UnitClass)                                 : Unit = get(RequestUnit(unit, productionCappedQuantity(unit, quantity)))
  def get(quantity: Int, unit: UnitClass, placementQuery: PlacementQuery) : Unit = get(RequestUnit(unit, productionCappedQuantity(unit, quantity), placementQueryArg = Some(placementQuery)))
  def get(quantity: Int, unit: UnitClass, labels: PlaceLabel*)            : Unit = get(quantity, unit, new PlacementQuery(unit).requireLabelYes(labels: _*))
  def get(quantity: Int, unit: UnitClass, base: Base)                     : Unit = get(quantity, unit, new PlacementQuery(unit).requireBase(base))
  def get(quantity: Int, unit: UnitClass, base: Base, labels: PlaceLabel*): Unit = get(quantity, unit, new PlacementQuery(unit).requireBase(base).requireLabelYes(labels: _*))
  def get(upgrade: Upgrade)                                               : Unit = get(RequestUpgrade(upgrade))
  def get(upgrade: Upgrade, level: Int)                                   : Unit = get(Get(level, upgrade))
  def get(tech: Tech)                                                     : Unit = get(RequestTech(tech))

  def once(upgrade: Upgrade)              : Unit = get(upgrade)
  def once(upgrade: Upgrade, level: Int)  : Unit = get(upgrade, level)
  def once(tech: Tech)                    : Unit = get(tech)
  def once(quantity: Int, unit: UnitClass): Unit = BuildOnce(this, Get(quantity, unit))
  def once(units: UnitClass*)             : Unit = units.foreach(once(1, _))

  def autosupply(): Unit = {
    With.scheduler.request(this, RequestAutosupply)
  }
  def pump(unitClass: UnitClass, maximumTotal: Int = 400, maximumConcurrently : Int = 400): Unit = {
    // Mutalisk zealot-stop lives in Pump itself (review fix M13 -
    // single choke for pump and pumpRatio paths alike).
    Pump(unitClass, maximumTotal, maximumConcurrently)
  }
  def pumpWorkers(oversaturate: Boolean = false, maximumTotal: Int = 75, maximumConcurrently: Int = 2): Unit = {
    val builderCount = ?(With.self.isTerran, 3, ?(With.self.isZerg, 2, 0))
    var max = ?(oversaturate, 15, 0) // 6 less than 21; one town hall can produce 6 workers in the time it takes to finish a new town hall
    With.geography.ourBases.foreach(base =>
      max += builderCount + 2 * base.minerals.count(_.resourcesLeft > 200) + base.gas.view
      .filter(_.resourcesLeft > 200)
      .map(_.gasMinersRequired)
      .sum)
    max = Math.max(max, 21)
    max = Math.min(max, maximumTotal)
    pump(With.self.workerClass, max, maximumConcurrently)
  }
  def pumpRatio(unitClass: UnitClass, minimum: Int, maximum: Int, ratios: Seq[MatchingRatio], round: Rounding = Rounding.Up): Unit = {
    PumpRatio(unitClass, minimum, maximum, ratios, round)
  }
  def pumpShuttleAndReavers(reavers: Int = 50, shuttleFirst: Boolean = true): Unit = {
    if (shuttleFirst && ! have(Protoss.RoboticsSupportBay)) {
      once(Protoss.Shuttle)
    }
    pump(Protoss.Reaver, Math.min(reavers, Math.max(2, 2 * units(Protoss.Shuttle))))
    if (have(Protoss.Reaver)) {
      pump(Protoss.Shuttle, 1 + units(Protoss.Reaver) / 2)
    }
  }
  def makeDarkArchons(): Unit = {
    With.blackboard.makeDarkArchons.set(true)
  }
  def makeArchons(energy: Int = 300): Unit = {
    With.blackboard.maximumArchonEnergy.set(energy)
  }
  def roll(key: String, probability: Double): Boolean = {
    With.strategy.roll(key, probability)
  }
  def upgradeContinuously(upgrade: Upgrade, maxLevel: Int = 3): Boolean = {
    UpgradeContinuously(upgrade, maxLevel)
  }
  def cancel(buildables: Buildable*): Unit = {
    With.blackboard.toCancel.set(With.blackboard.toCancel() ++ buildables)
  }
  def pumpGasPumps(quantity: Int = 400): Unit = {
    val pumpType            = With.self.gasClass
    val eligibleBases       = With.geography.ourBases.filter(base => base.townHall.exists(_.remainingCompletionFrames <= pumpType.buildFrames)).sortBy(-_.gasLeft).sortBy(_.townHall.exists(_.complete))
    val eligibleGas         = eligibleBases.flatMap(_.gas)
    val eligibleGasToTake   = eligibleGas.filter(_.player.isNeutral)
    val eligibleBlueprints  = eligibleGasToTake.map(_.tileTopLeft)
    val gasToRequest        = Math.min(quantity, eligibleGas.size)
    get(gasToRequest, pumpType)
  }
  def takeOurGas(): Unit = {
    get(1, Protoss.Assimilator, new PlacementQuery(Protoss.Assimilator).requireBase(With.geography.ourBases: _*))
  }
  def stealGas(): Unit = {
    With.scouting.enemyMain
      .filter(main => main.gas.length == 1 && main.gas.forall(_.isNeutral) && main.ourUnits.exists(IsWorker))
      .foreach(main => get(1, Protoss.Assimilator, new PlacementQuery(Protoss.Assimilator).requireBase(main)))
  }

  def microSlush(minerals: Int): Unit = {
    get(RequestMicroSlush(minerals))
  }

  // For expansion logic, avoid relying on info from Geography, which can lag and cause float or potentially double-expanding
  private def completeBases       : Int = ourBaseTownHalls.count(b => b.complete)
  private def completeMiningBases : Int = ourBaseTownHalls.count(b => b.complete && b.base.exists(isMiningBase))

  def expandNTimes        (times: Int, reason: String = "")    : Unit = if (times > 0) {
    // Expansion ledger (ported from f/step-a): name the reason this
    // allowance happened, at the seam - first reason per base number
    // wins. Divergence: this tree's get() returns Unit (no queue-entry
    // verdict), so the note fires on request issue; f/step-a gates it
    // on the request entering the sim queue. Phantom notes (allowance
    // never built) stay invisible: render filters to completed bases.
    val existing = unitsComplete(With.self.townHallClass)
    get(times + existing, With.self.townHallClass)
    (1 to times).foreach(i => ExpansionReasons.note(existing + i, reason))
  }
  def expandOnce()                        : Unit = expandNTimes(1)
  def expandOnce(reason: String)          : Unit = expandNTimes(1, reason)
  def requireBases        (count: Int, reason: String = "")    : Unit = expandNTimes(count - completeBases, reason)
  def requireMiningBases  (count: Int, reason: String = "")    : Unit = expandNTimes(count - completeMiningBases, reason)
  def approachBases       (count: Int, reason: String = "")    : Unit = if (completeBases        < count) expandNTimes(1, reason)
  def approachMiningBases (count: Int, reason: String = "")    : Unit = if (completeMiningBases  < count) expandNTimes(1, reason)
  def maintainMiningBases (max: Int = 10, reason: String = "") : Unit = {
    val cap = Math.min(max, With.geography.maxMiningBasesOurs)
    // Refusal ledger (owner order 2026-12-22): when the geography
    // cap itself is the binding constraint, name it on the board
    // instead of silently not expanding.
    if (completeMiningBases >= cap)
      ExpansionReasons.refuse(
        if (reason.nonEmpty) reason + " - mining-base cap " + cap + " reached"
        else "Mining-base cap " + cap + " reached")
    approachMiningBases(cap, reason)
  }

  /** Cannon clamp against the query's OWN accepted existing
    * (review fix B2/minor): MacroSim's placement diff counts
    * accepted-by-query units, so the clamp must count the same set
    * - physical base counts over-clamped wall/label-mismatched
    * cannons the sim cannot see. Non-cannons pass through. */
  def cannonQuantityForQuery(quantity: Int, unitClass: UnitClass, query: PlacementQuery): Int =
    if (unitClass == Protoss.PhotonCannon) {
      val accepted = With.units.ours.count(u =>
        Protoss.PhotonCannon(u) && query.acceptExisting(u.tileTopLeft))
      cannonTotalClamped(quantity, accepted)
    } else quantity

  /** Cannon spacing anchors (owner order 2026-12-30): every
    * cannon standing or rising at this base keeps new cannon
    * foundations at least cannonSpacingTiles away. Shared by
    * every direct cannon seam (plans included) so spacing is
    * one invariant, not one call site's habit. */
  def cannonSpacingAnchors(query: PlacementQuery, base: Base): PlacementQuery = {
    base.ourUnits.view.filter(Protoss.PhotonCannon(_)).foreach(cannon =>
      query.requireFarEuclidean(cannon.tileTopLeft, cannonSpacingTiles))
    query
  }

  def buildDefensesAtBase(count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel], base: Base): Unit = {
    // Hard per-base cannon ceiling (owner order 2026-12-26): the
    // desired TOTAL at this base never exceeds the cap - MacroSim
    // quantity is a total diffed against accepted existing, so the
    // clamp bounds the total (cannonTotalClamped), never the slots
    // left (review fix: slots-left clamping starved want-6-over-2
    // to one order and want-4-over-3 to none).
    def query(unitClass: UnitClass) = {
      val placementQuery = new PlacementQuery(unitClass)
        .requireBase(base)
        .requireLabelYes(PlaceLabels.Defensive)
        .preferLabelYes(labels: _*)
      // Cannon spacing (owner order 2026-12-30): a new cannon at
      // this base stands at least cannonSpacingTiles (true
      // center distance) from every cannon already standing or
      // rising here - coverage must spread, not fold onto one
      // patch. Foundation acceptance only: acceptExisting still
      // counts every physical cannon toward the desired total.
      if (defenseClass == Protoss.PhotonCannon && unitClass == Protoss.PhotonCannon)
        cannonSpacingAnchors(placementQuery, base)
      placementQuery
    }
    // Natural cannon cap (owner order 2026-12-30): below 120
    // supply the natural desired total clamps to one cannon
    // however the request was computed (floor or plan calls).
    val cappedCount =
      if (defenseClass == Protoss.PhotonCannon && base.isOurNatural)
        naturalCannonTargetCap(isNaturalBase = true, supplyUsed200 = With.self.supplyUsed200, requestedTarget = count)
      else count
    // One new cannon per tick at a base (review fix): anchors
    // are a snapshot - a same-tick batch could place siblings
    // inside the spacing band off one query. Stepping the
    // desired total to accepted+1 re-anchors every tick as
    // each probe's cannon becomes physical.
    val steppedCount =
      if (defenseClass == Protoss.PhotonCannon) {
        val accepted = With.units.ours.count(u =>
          Protoss.PhotonCannon(u) && query(defenseClass).acceptExisting(u.tileTopLeft))
        math.min(cappedCount, accepted + 1)
      } else cappedCount
    val effectiveCount = cannonQuantityForQuery(steppedCount, defenseClass, query(defenseClass))
    if (effectiveCount > 0) {
      BuildDefense(effectiveCount, defenseClass, query)
    }
  }

  def buildDefensesAt(count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel], bases: Seq[Base]): Unit = {
    bases.foreach(buildDefensesAtBase(count, defenseClass, labels, _))
  }

  def buildDefenseAtBases         (count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel]): Unit = buildDefensesAt(count, defenseClass, labels, With.geography.ourBases)
  def buildDefenseAtMain          (count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel]): Unit = buildDefensesAt(count, defenseClass, labels, Seq(With.geography.ourMain))
  def buildDefenseAtNatural       (count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel]): Unit = buildDefensesAt(count, defenseClass, labels, Seq(With.geography.ourNatural))
  def buildDefenseAtFoyer         (count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel]): Unit = buildDefensesAt(count, defenseClass, labels, Seq(With.geography.ourFoyer))
  def buildDefenseAtExpansions    (count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel]): Unit = buildDefensesAt(count, defenseClass, labels, With.geography.ourBases.filterNot(_.isOurMain).filterNot(_.isOurNatural))
  def buildDefenseAtOpenings      (count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel]): Unit = buildDefensesAt(count, defenseClass, labels, With.geography.ourMetros.flatMap(m => m.exits.flatMap(_.zones.flatMap(_.bases)).filter(m.bases.contains)))

  def buildCannonsAtBases         (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtBases       (count, Protoss.PhotonCannon,   labels)

  /** Base cannon floor (owner order 2026-12-23, generalized same
    * day): every base - main, natural, expansions, ones still
    * building (all in ourBases once construction starts) - holds
    * the air-harass minimum of photon cannons, keyed on the live
    * count of enemy air units that can shoot ground workers
    * (mutalisks vs Zerg, wraiths vs Terran, corsairs/scouts vs
    * Protoss). Placement rides the existing DefendAir template
    * points (hall-adjacent cannon spots, near the mineral line).
    * Called for every plan from GameplanImperative.onUpdate;
    * Protoss-only by construction.
    *
    * Per-base target (owner order 2026-12-26, MacroCounting.
    * cannonTargetForBase is the max over criteria): the air
    * minimum above; a rich-bank floor of three at every base
    * still holding minerals past 2000 banked; +1 over the
    * completed count (cap three) at every base after mutalisk/
    * vulture harassment at THIS base - see harassedRecentlyAt;
    * and the vulture floor (owner order 2026-12-27): more than
    * one sighted enemy vulture puts one cannon at every base
    * from sighting on, two enemy-killed workers double it.
    * Note: placement-request diffs count physical units only
    * (MacroSim), so a plan air-branch requesting the same base in
    * the same tick adds on top of this floor (FE/GateCore formulas
    * already exceed it). */
  def ensureBaseDefenseMinimums(): Unit = {
    // umsMode guard (review fix M8): baseless duel maps have no
    // macro economy to floor cannons from - same absent-input
    // exemption bankFloor/expandWhenBanked/extender already carry.
    if (With.self.isProtoss && ! With.umsMode) {
      val minimum = minimumCannonsPerBase(enemyAirAntiGroundCount)
      // Vulture expansion defense (owner order 2026-12-27): the
      // floor arms on presence alone - more than one sighted
      // vulture puts a cannon at every base in ourBases (main,
      // natural and expansions still under construction alike).
      // Worker-loss line is separate and standalone: two dead
      // workers (lifetime, any cause, Terran-gated here at the
      // seam) floor every base at two cannons. The kernel stays
      // pure numbers.
      val vultures = enemyVultureCount
      val lostWorkers = if (enemyIsTerran) workersLost else 0
      With.geography.ourBases.foreach { base =>
        val completed = base.ourUnits.count(u => Protoss.PhotonCannon(u) && u.complete)
        val target = cannonTargetForBase(
          airMinimum = minimum,
          minerals = With.self.minerals,
          // Rich floor keys on a base still actually mining
          // (review fix): one patch left does not earn three cannons.
          baseHasMinerals = isMiningBase(base),
          // Per-base read (review fix): a mutalisk proven at the
          // natural no longer raises every other base's floor -
          // the criterion is local to the base it hit.
          harassedRecently = harassedRecentlyAt(base),
          completedCannons = completed,
          enemyVultures = vultures,
          workersLost = lostWorkers,
          // Lurker demand folded into the single floor decider
          // (review fix): lurkers proven within fifteen ground
          // tiles of THIS base raise its target (local, like
          // the harass criterion above).
          lurkersThreateningBase = With.units.enemy.count(e =>
            e.alive && e.likelyStillThere && Zerg.Lurker(e) &&
              e.tile.groundTiles(base.heart.center) <= LurkerCannonDefense.lurkerThreatTiles))
        if (target > 0) {
          buildDefensesAtBase(target, Protoss.PhotonCannon, Seq(PlaceLabels.DefendAir), base)
        }
      }
    }
  }

  /** Harassment read (seam, per base - review fix): THIS base under
    * mutalisk/vulture attack - a remembered harasser inside fifteen
    * ground tiles of it whose workers or buildings took damage
    * inside the ten-second window (owner order 2026-12-26).
    * Presence alone does not count; neither does damage without
    * the harasser. (Was a global boolean: one proven expansion
    * raised every base's cannon floor.) */
  private def harassedRecentlyAt(base: Base): Boolean = {
    val nearHarassers = With.units.enemy.view.count(e =>
      e.alive && e.likelyStillThere && e.isAny(Zerg.Mutalisk, Terran.Vulture) &&
        e.tile.groundTiles(base.heart.center) <= 15)
    val damagedNear = With.units.ours.exists(u =>
      u.alive && (IsWorker(u) || u.unitClass.isBuilding) &&
        u.tile.groundTiles(base.heart.center) <= 15 &&
        With.framesSince(u.lastFrameTakingDamage) <= harassWindowFrames)
    harassedRecentlyApplies(nearHarassers, damagedNear)
  }

  /** Banked-minerals expansion fallback (owner order 2026-12-23):
    * minerals past the bank line with fewer bases than the cap
    * take the next base. Called from GameplanImperative basics;
    * plan-driven expansion still runs on top of it. The umsMode
    * guard names the absent input: UMS duel maps have no macro
    * economy to bank from (rule 39). */
  def expandWhenBanked(): Unit = {
    // Cap counts COMPLETE town halls (review fix): ourBases.size
    // spends the cap on mined-out bases - the motivating Crona
    // case (banked wealth, three bases, one mined out).
    val completeTownHalls = With.geography.ourBases.count(_.townHall.exists(_.complete))
    if ( ! With.umsMode
      && expansionFallbackApplies(With.self.minerals, completeTownHalls)) {
      expandOnce("Banked minerals")
    }
  }
  def buildCannonsAtMain          (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtMain        (count, Protoss.PhotonCannon,   labels)
  def buildCannonsAtNatural       (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtNatural     (count, Protoss.PhotonCannon,   labels)
  def buildCannonsAtFoyer         (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtFoyer       (count, Protoss.PhotonCannon,   labels)
  def buildCannonsAtExpansions    (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtExpansions  (count, Protoss.PhotonCannon,   labels)
  def buildCannonsAtOpenings      (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtOpenings    (count, Protoss.PhotonCannon,   labels)
  def buildBatteriesAtBases       (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtBases       (count, Protoss.ShieldBattery,  labels)
  def buildBatteriesAtMain        (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtMain        (count, Protoss.ShieldBattery,  labels)
  def buildBatteriesAtNatural     (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtNatural     (count, Protoss.ShieldBattery,  labels)
  def buildBatteriesAtFoyer       (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtFoyer       (count, Protoss.ShieldBattery,  labels)
  def buildBatteriesAtExpansions  (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtExpansions  (count, Protoss.ShieldBattery,  labels)
  def buildBatteriesAtOpenings    (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtOpenings    (count, Protoss.ShieldBattery,  labels)
  def buildBunkersAtBases         (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtBases       (count, Terran.Bunker,          labels)
  def buildBunkersAtMain          (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtMain        (count, Terran.Bunker,          labels)
  def buildBunkersAtNatural       (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtNatural     (count, Terran.Bunker,          labels)
  def buildBunkersAtFoyer         (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtFoyer       (count, Terran.Bunker,          labels)
  def buildBunkersAtExpansions    (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtExpansions  (count, Terran.Bunker,          labels)
  def buildBunkersAtOpenings      (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtOpenings    (count, Terran.Bunker,          labels)
  def buildTurretsAtBases         (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtBases       (count, Terran.MissileTurret,   ?(labels.contains(DefendEntrance) || labels.contains(DefendGround), labels, labels :+ DefendAir))
  def buildTurretsAtMain          (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtMain        (count, Terran.MissileTurret,   ?(labels.contains(DefendEntrance) || labels.contains(DefendGround), labels, labels :+ DefendAir))
  def buildTurretsAtNatural       (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtNatural     (count, Terran.MissileTurret,   ?(labels.contains(DefendEntrance) || labels.contains(DefendGround), labels, labels :+ DefendAir))
  def buildTurretsAtFoyer         (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtFoyer       (count, Terran.MissileTurret,   ?(labels.contains(DefendEntrance) || labels.contains(DefendGround), labels, labels :+ DefendAir))
  def buildTurretsAtExpansions    (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtExpansions  (count, Terran.MissileTurret,   ?(labels.contains(DefendEntrance) || labels.contains(DefendGround), labels, labels :+ DefendAir))
  def buildTurretsAtOpenings      (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtOpenings    (count, Terran.MissileTurret,   ?(labels.contains(DefendEntrance) || labels.contains(DefendGround), labels, labels :+ DefendAir))
  def buildSunkensAtBases         (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtBases       (count, Zerg.SunkenColony,      labels :+ DefendGround)
  def buildSunkensAtMain          (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtMain        (count, Zerg.SunkenColony,      labels :+ DefendGround)
  def buildSunkensAtNatural       (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtNatural     (count, Zerg.SunkenColony,      labels :+ DefendGround)
  def buildSunkensAtFoyer         (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtFoyer       (count, Zerg.SunkenColony,      labels :+ DefendGround)
  def buildSunkensAtExpansions    (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtExpansions  (count, Zerg.SunkenColony,      labels :+ DefendGround)
  def buildSunkensAtOpenings      (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtOpenings    (count, Zerg.SunkenColony,      labels :+ DefendGround)
  def buildSporesAtBases          (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtBases       (count, Zerg.SporeColony,       labels :+ DefendAir)
  def buildSporesAtMain           (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtMain        (count, Zerg.SporeColony,       labels :+ DefendAir)
  def buildSporesAtNatural        (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtNatural     (count, Zerg.SporeColony,       labels :+ DefendAir)
  def buildSporesAtFoyer          (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtFoyer       (count, Zerg.SporeColony,       labels :+ DefendAir)
  def buildSporesAtExpansions     (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtExpansions  (count, Zerg.SporeColony,       labels :+ DefendAir)
  def buildSporesAtOpenings       (count: Int, labels: PlaceLabel*): Unit = buildDefenseAtOpenings    (count, Zerg.SporeColony,       labels :+ DefendAir)

  def wallPlacement   (unitClass: UnitClass)                : PlacementQuery  = new PlacementQuery(unitClass).preferLabelYes().preferLabelNo().preferZone(With.geography.ourFoyer.edges.flatMap(_.zones).distinct: _*).preferBase().preferTile()
  def buildInWall     (quantity: Int, unitClass: UnitClass) : Unit            = { val q = wallPlacement(unitClass).requireLabelYes(PlaceLabels.Wall); val n = cannonQuantityForQuery(quantity, unitClass, q); if (n > 0) get(n, unitClass, q) }
  def tryBuildInWall  (quantity: Int, unitClass: UnitClass) : Unit            = { val q = wallPlacement(unitClass).preferLabelYes(PlaceLabels.Wall); val n = cannonQuantityForQuery(quantity, unitClass, q); if (n > 0) get(n, unitClass, q) }

  def fillMacroHatches(totalHatcheryCount: Int, preferredBases: Base*): Unit = {
    get(
      totalHatcheryCount,
      Zerg.Hatchery,
      new PlacementQuery(Zerg.Hatchery)
        .foundationSource(FoundationSources.Default)
        .requireLabelYes()
        .preferLabelYes(MacroHatch)
        .preferBase(
          Maff.orElse(
            preferredBases,
            With.geography.ourMiningBases,
            With.geography.ourBases,
            With.geography.ourMetros.flatMap(_.bases),
            With.geography.ourBasesAndSettlements).toSeq: _*))
  }

  def sneakyCitadel(): Unit = {
    SneakyCitadel()
  }
}