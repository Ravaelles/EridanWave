package Macro.Actions

import Debugging.{ErrorLedger, Probe}
import Debugging.CherryVis.CherryVis
import Gameplans.Protoss.PvP.AntiDTCannon
import Information.Battles.ArmyStrength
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

  def get(item: RequestBuildable): Boolean = {
    if (item.unit.exists(_ == Protoss.Shuttle) && ! canProduceShuttle()) return false
    if (item.unit.exists(u => productionVetoed(u).isDefined)) return false

    With.scheduler.request(this, item)
    true
  }
  def get(units: UnitClass*)                                              : Unit = units.foreach(get(1, _))
  def get(unit: UnitClass, placementQuery: PlacementQuery)                : Unit = get(1, unit, placementQuery)
  def get(unit: UnitClass, base: Base)                                    : Unit = get(1, unit, base)
  def get(quantity: Int, unit: UnitClass)                                 : Unit = get(RequestUnit(unit, quantity))
  def get(quantity: Int, unit: UnitClass, placementQuery: PlacementQuery) : Unit = get(RequestUnit(unit, quantity, placementQueryArg = Some(placementQuery)))
  def get(quantity: Int, unit: UnitClass, labels: PlaceLabel*)            : Unit = get(quantity, unit, new PlacementQuery(unit).requireLabelYes(labels: _*))
  def get(quantity: Int, unit: UnitClass, base: Base)                     : Unit = get(quantity, unit, new PlacementQuery(unit).requireBase(base))
  def get(quantity: Int, unit: UnitClass, base: Base, labels: PlaceLabel*): Unit = get(quantity, unit, new PlacementQuery(unit).requireBase(base).requireLabelYes(labels: _*))
  /** Emergency order (owner order, BetaStar zero-cannon): the
    * request jumps the sim queue - its minerals reserve ahead
    * of the pump queue instead of sliding right every replan. */
  def getUrgent(unit: UnitClass)                                          : Unit = get(RequestUnit(unit, 1, urgentArg = true))
  def get(upgrade: Upgrade)                                               : Unit = get(RequestUpgrade(upgrade))
  def get(upgrade: Upgrade, level: Int)                                   : Unit = get(Get(level, upgrade))
  def get(tech: Tech)                                                     : Unit = get(RequestTech(tech))

  def once(upgrade: Upgrade)              : Unit = get(upgrade)
  def once(upgrade: Upgrade, level: Int)  : Unit = get(upgrade, level)
  def once(tech: Tech)                    : Unit = get(tech)
  def once(quantity: Int, unit: UnitClass): Unit = {
    if (unit == Protoss.Shuttle && ! canProduceShuttle()) return
    if (productionVetoed(unit).isDefined) return

    BuildOnce(this, Get(quantity, unit))
  }
  def once(units: UnitClass*)             : Unit = units.foreach(once(1, _))

  def autosupply(): Unit = {
    With.scheduler.request(this, RequestAutosupply)
  }
  def pump(unitClass: UnitClass, maximumTotal: Int = 400, maximumConcurrently : Int = 400): Unit = {
    if (unitClass == Protoss.Shuttle && ! canProduceShuttle()) return
    if (productionVetoed(unitClass).isDefined) return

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
    max = PumpWorkers.capTotal(Math.min(max, maximumTotal))
    pump(With.self.workerClass, max, maximumConcurrently)
  }
  def pumpRatio(unitClass: UnitClass, minimum: Int, maximum: Int, ratios: Seq[MatchingRatio], round: Rounding = Rounding.Up): Unit = {
    PumpRatio(unitClass, minimum, maximum, ratios, round)
  }
  /**
   * Shuttle veto (CanProduceShuttle seam): one home for every "should we
   * even queue a Shuttle" question, so gameplans stop re-deciding it.
   * Observers demanded (ever ordered, or queued this frame), a short
   * Dragoon line vs Protoss, or a non-crushing units score all hold it.
   * Vetoes ride the ShuttleVeto probe so a missing Shuttle is answerable.
   */
  def canProduceShuttle(): Boolean = {
    val observerDemanded = unitsEver(Protoss.Observatory) > 0 || unitsEver(Protoss.Observer) > 0 ||
      With.scheduler.requests.exists(_.request.unit.exists(u => u == Protoss.Observatory || u == Protoss.Observer))
    val enemyIsProtoss = With.enemies.exists(_.isProtoss)
    val dragoons = units(Protoss.Dragoon)
    val unitsScore = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits)
    val produce = CanProduceShuttle.canProduce(observerDemanded, enemyIsProtoss, dragoons, unitsScore)
    if ( ! produce) Probe.note("ShuttleVeto", 0, f"obs=$observerDemanded p=$enemyIsProtoss dragoons=$dragoons score=$unitsScore%.0f")

    produce
  }
  /**
   * Policy veto seam (one home for "may this be requested at all"):
   * gathers the game-read facts and folds them through
   * `ProductionPolicy` - every `once`/`pump`/`get` consults it, so no
   * production path can bypass a registered gate. Vetoes ride the
   * ProductionVeto probe so a missing hull is answerable.
   */
  def productionVetoed(unit: UnitClass): Option[ProductionPolicy.Veto] = {
    val veto = ProductionPolicy.veto(unit, ProductionPolicy.Facts(
      dragoons          = units(Protoss.Dragoon),
      enemyIsProtoss    = With.enemies.exists(_.isProtoss),
      enemyCannonKnown  = enemyHasShown(Protoss.PhotonCannon),
      haveReaver        = have(Protoss.Reaver),
      haveBay           = have(Protoss.RoboticsSupportBay),
      templars          = units(Protoss.HighTemplar),
      enemyIsZerg       = With.enemies.exists(_.isZerg),
      reavers           = units(Protoss.Reaver)))
    if (veto.isDefined) Probe.note("ProductionVeto", 0, unit.toString + ":" + veto.get.label)
    veto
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
  // Cancel-order log dedup (owner order): one CherryVis line per
  // buildable per ten seconds - per-frame branches re-issuing the
  // same cancel cannot spam the logs tab, loops still show.
  private val cancelLoggedAt = scala.collection.mutable.HashMap.empty[Buildable, Int]
  private val cancelBlockedAt = scala.collection.mutable.HashMap.empty[Buildable, Int]
  private var lastCancelLogFrame: Int = -1
  private var cancelSetFrame: Int = -1

  /** Cancel warranted (thin seam): something matching is actually
    * morphing, training, upgrading or researching right now.
    * Per-tick callers (plan swap-outs) stop refreshing the set
    * the moment nothing morphs - the accumulated set used to
    * cancel the same Gateway thousands of times (Steamhammer
    * f722 churn). */
  private def cancelWarranted(b: Buildable): Boolean =
    With.units.ours.exists(u =>
      (! u.complete && u.unitClass == b) ||
        u.trainee.exists(_.unitClass == b) ||
        u.upgradeProducing.contains(b) ||
        u.techProducing.contains(b))

  def cancel(buildables: Buildable*): Unit = {
    // Cannon-intent block (owner order, BetaStar f4674 churn):
    // in a Protoss mirror with a Photon Cannon pending, no cancel
    // orders land at all, whatever the branch - the narrow
    // funding emergency runs before the cannon queues (see
    // AntiDTCannon.fundingCancelAllowed), everything after that
    // was the queue thrashing trainees, upgrades and tech.
    val cannonPending = With.tactics.produce.queue.exists(p => p.request.unit.contains(Protoss.PhotonCannon))
    if (AntiDTCannon.cannonIntentBlocksCancel(With.enemies.exists(_.isProtoss), cannonPending)) {
      buildables.foreach(b => {
        if (With.frame < lastCancelLogFrame) { cancelLoggedAt.clear(); cancelBlockedAt.clear() }
        lastCancelLogFrame = With.frame
        if (With.frame - cancelBlockedAt.getOrElse(b, -100000) >= 240) {
          cancelBlockedAt(b) = With.frame
          val line = f"CANCEL BLOCKED order $b at ${With.frame} banked=${With.self.minerals.toInt} cannon-pending"
          CherryVis.log(line)
          ErrorLedger.note(
            "CancelBlocked.at." + b.toString,
            ErrorLedger.Priority.Low,
            line)
        }
      })

      return
    }

    // Warranted only (owner order, Steamhammer churn): orders
    // with nothing morphing land nowhere, and the set REPLACES
    // per frame instead of accumulating forever - a class once
    // cancelled used to stay cancellable for the whole game.
    val warranted = buildables.filter(cancelWarranted)
    warranted.foreach(b => {
      if (With.frame < lastCancelLogFrame) cancelLoggedAt.clear()
      lastCancelLogFrame = With.frame
      if (With.frame - cancelLoggedAt.getOrElse(b, -100000) >= 240) {
        cancelLoggedAt(b) = With.frame
        val line = f"CANCELLED order $b at ${With.frame} banked=${With.self.minerals.toInt}"
        CherryVis.log(line)
        ErrorLedger.note(
          "CancelOrders.at." + b.toString,
          ErrorLedger.Priority.Low,
          line)
      }
    })
    if (With.frame != cancelSetFrame) {
      With.blackboard.toCancel.set(warranted.toVector)
      cancelSetFrame = With.frame
    } else {
      With.blackboard.toCancel.set(With.blackboard.toCancel() ++ warranted.filterNot(With.blackboard.toCancel().contains))
    }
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
    // Expansion ledger (owner order): name the reason this allowance
    // happened, at the seam - first reason per base number wins, and
    // only when the order actually enters the queue (review fix):
    // a vetoed request never records an allowance that never happened.
    val existing = unitsComplete(With.self.townHallClass)
    if (get(RequestUnit(With.self.townHallClass, times + existing)))
      (1 to times).foreach(i => ExpansionReasons.note(existing + i, reason))
  }
  def expandOnce()                        : Unit = expandNTimes(1)
  def expandOnce(reason: String)          : Unit = expandNTimes(1, reason)
  def requireBases        (count: Int, reason: String = "")    : Unit = expandNTimes(count - completeBases, reason)
  def requireMiningBases  (count: Int, reason: String = "")    : Unit = expandNTimes(count - completeMiningBases, reason)
  def approachBases       (count: Int, reason: String = "")    : Unit = if (completeBases        < count) expandNTimes(1, reason)
  def approachMiningBases (count: Int, reason: String = "")    : Unit = if (completeMiningBases  < count) expandNTimes(1, reason)
  def maintainMiningBases (max: Int = 10, reason: String = "") : Unit = approachMiningBases(Math.min(max, With.geography.maxMiningBasesOurs), reason)

  def buildDefensesAtBase(count: Int, defenseClass: UnitClass, labels: Seq[PlaceLabel], base: Base): Unit = {
    if (count > 0) {
      def query(unitClass: UnitClass) = new PlacementQuery(unitClass)
        .requireBase(base)
        .requireLabelYes(PlaceLabels.Defensive)
        .preferLabelYes(labels: _*)
      // Wide fallback (owner order, BetaStar series): a base whose
      // Defensive pool is empty (Tau Cross natural: zero pylon
      // slots) still gets its defense - the labels aim as
      // preferences, the requirement must not starve the request
      // to no-site for whole games.
      def wideQuery(unitClass: UnitClass) = new PlacementQuery(unitClass)
        .requireBase(base)
        .preferLabelYes(PlaceLabels.Defensive +: labels: _*)
      def effectiveQuery(unitClass: UnitClass) = {
        val strict = query(unitClass)
        if (strict.foundations.isEmpty) wideQuery(unitClass) else strict
      }
      BuildDefense(count, defenseClass, effectiveQuery)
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
  def buildInWall     (quantity: Int, unitClass: UnitClass) : Unit            = { get(quantity, unitClass, wallPlacement(unitClass)  .requireLabelYes(PlaceLabels.Wall)) }
  def tryBuildInWall  (quantity: Int, unitClass: UnitClass) : Unit            = { get(quantity, unitClass, wallPlacement(unitClass)  .preferLabelYes(PlaceLabels.Wall))  }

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