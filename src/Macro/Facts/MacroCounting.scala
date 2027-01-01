package Macro.Facts

import Information.Fingerprinting.Fingerprint
import Information.Geography.Types.Base
import Lifecycle.With
import Performance.Cache
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.Techs.Tech
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import ProxyBwapi.Upgrades.Upgrade
import Strategery.StarCraftMap
import Strategery.Strategies.Strategy
import Utilities.?
import Utilities.Latch
import Utilities.Time.{FrameCount, Minutes}
import Utilities.UnitFilters._
import bwapi.Race

/**
  * Standardized ways of counting things for use in macro plans
  */
trait MacroCounting {

  def frame: Int = With.frame
  def after   (gameTime: FrameCount): Boolean = frame > gameTime()
  def before  (gameTime: FrameCount): Boolean = frame < gameTime()

  def gas               : Int = With.self.gas
  def minerals          : Int = With.self.minerals
  def gatheredGas       : Int = With.self.gatheredGas
  def gatheredMinerals  : Int = With.self.gatheredMinerals
  def supplyUsed400     : Int = With.self.supplyUsed400
  def supplyTotal400    : Int = With.self.supplyTotal400
  def supplyUsed200     : Int = supplyUsed400 / 2 // floor, matching With.self.supplyUsed200 (review fix A7: the ceil drifted one over on odd supplyUsed400)
  def supplyTotal200    : Int = supplyTotal400 / 2
  def supplyBlocked: Boolean = supplyUsed200 >= supplyTotal200
  def saturated: Boolean = units(IsWorker) >= Math.min(60, With.geography.ourBases.view.map(b => b.minerals.size* 2 + b.gas.size * 3).sum)

  private val _armySupply200 = new Cache(() => With.units.ours.filter(u => IsWarrior(u) && u.complete).map(_.unitClass.supplyRequired400).sum / 2)
  def armySupply200: Int = _armySupply200()

  // Mineout threshold is  "how much we can mine from a patch in the time it takes to build a new town hall"
  // 7 patch/base * (200mins/patch = (75secs building + 20secs travel)/base * 24frames/sec * 0.044minerals/worker * 2workers/patch)
  private val minedOutThreshold = 7 * 200
  def bases: Int = With.geography.ourBases.size
  def miningBases: Int = With.geography.ourMiningBases.size
  def ourBaseTownHalls: Iterable[FriendlyUnitInfo] = With.units.ours.filter(IsTownHall).filter(u => u.base.map(_.townHallTile).exists(u.tileTopLeft.tileDistanceManhattan(_) <= 3))
  def isMiningBase(base: Base): Boolean = base.minerals.size >= 5 && base.mineralsLeft > minedOutThreshold
  def mineralOnlyBase: Boolean = With.geography.ourMiningBases.exists(_.gas.isEmpty)
  def gasPumps: Int = With.geography.ourBases.map(_.gas.view.filter(_.isOurs).count(_.gasLeft > 300)).sum

  def techStarted(tech: Tech): Boolean = {
    techComplete(tech, tech.researchFrames)
  }

  def techComplete(tech: Tech, withinFrames: Int = 0): Boolean = {
    tech() || (withinFrames >= 0 && With.units.ours.exists(u => u.teching && u.techingType == tech && u.remainingTechFrames <= withinFrames))
  }

  def anyUpgradeStarted(upgrades: Upgrade*): Boolean = {
    upgrades.exists(upgradeStarted(_, 1))
  }

  def upgradeStarted(upgrade: Upgrade, level: Int = 1): Boolean = {
    upgradeComplete(upgrade, level, upgrade.upgradeFrames.getOrElse(level, upgrade.upgradeFrames.values.last))
  }

  def upgradeComplete(upgrade: Upgrade, level: Int = 1, withinFrames: Int = 0): Boolean = {
    upgrade(level) || (
      upgrade(level - 1)
      && withinFrames > 0
      && With.units.ours.exists(unit =>
        unit.upgrading
        && unit.upgradingType == upgrade
        && unit.remainingUpgradeFrames <= withinFrames))
  }

  def units(matchers: UnitFilter*): Int = (
    With.units.countOurs(IsAny(matchers: _*)) +
      ?(
        With.self.isZerg,
        With.units.ours.map(u => ?(matchers.contains(u.buildType), u.buildType.copiesProduced, 0)).sum,
        0)
  )

  def unitsComplete(matchers: UnitFilter*): Int = {
    With.units.countOurs(IsAll(IsComplete, IsAny(matchers: _*)))
  }

  def unitsCompleteFor(frames: Int, matchers: UnitFilter*): Int = {
    With.units.countOurs(IsAll(IsCompleteFor(frames), IsAny(matchers: _*)))
  }

  def unitsEver(matchers: UnitFilter*): Int = {
    With.units.countEverOurs(_.isAny(matchers: _*))
  }

  def unitsEverComplete(matchers: UnitFilter*): Int = {
    With.units.countEverOurs(u => u.isAny(matchers: _*) && u.complete)
  }

  /** Units completed DURING play (end-of-game Produced display,
    * owner order 2026-12-27): ever-complete minus the starting
    * roster, whose hulls complete at frame ~0. Display only -
    * gameplan reads keep unitsEverComplete above. */
  def unitsProduced(matchers: UnitFilter*): Int = {
    With.units.countEverOurs(u => u.isAny(matchers: _*) && u.complete && u.completionFrame > 1)
  }

  def existsEver(matchers: UnitFilter*): Boolean = {
    matchers.exists(unitsEver(_) > 0)
  }

  def have(matchers: UnitFilter*): Boolean = {
    With.units.existsOurs(matchers: _*)
  }

  def haveComplete(matchers: UnitFilter*): Boolean = {
    With.units.existsOurs(IsAll(IsComplete, IsAny(matchers: _*)))
  }

  def haveEver(matchers: UnitFilter*): Boolean = {
    matchers.exists(With.units.existsEverOurs(_))
  }

  def haveEverComplete(matchers: UnitFilter*): Boolean = {
    matchers.exists(m => With.units.existsEverOurs(u => m(u) && u.complete))
  }

  def framesUntilUnit(unitClass: UnitClass): Int = {
    With.projections.unit(unitClass)
  }

  def framesUntilTech(tech: Tech): Int = {
    With.projections.tech(tech)
  }

  def framesUntilUpgrade(upgrade: Upgrade, level: Int = 1): Int = {
    With.projections.upgrade(upgrade, level)
  }

  def haveGasForTech(tech: Tech): Boolean = {
    gas >= tech.gasPrice || techComplete(tech)
  }

  def haveGasForUpgrade(upgrade: Upgrade, level: Int = 1): Boolean = {
    gas >= upgrade.gasCost(level) || upgradeComplete(upgrade, level, upgrade.upgradeFrames(level))
  }

  def haveGasForUnit(unitClass: UnitClass, quantity: Int = 1): Boolean = {
    gas >= Math.max(0, quantity - units(unitClass)) * unitClass.gasPrice
  }

  def haveMineralsForUnit(unitClass: UnitClass, quantity: Int = 1): Boolean = {
    minerals >= Math.max(0, quantity - units(unitClass)) * unitClass.mineralPrice
  }

  def safeDefending: Boolean = {
    confidenceDefending11 >= 0.0
  }

  def safePushing: Boolean = {
    confidenceSlugging11 + Math.max(0, confidenceSkirmishing11) > 0.2 || killPotential
  }

  def killPotential: Boolean = {
    confidenceAttacking11 > 0.5
  }

  def safeSkirmishing: Boolean = {
    confidenceSkirmishing11 > 0.25 || skirmishBetterThanDefense
  }

  def skirmishBetterThanDefense: Boolean = {
    confidenceSkirmishing11 > confidenceDefending11 + 0.25
  }

  def confidenceDefending11   : Double = With.battles.globalDefend  .judgement.map(_.confidence11Total).getOrElse(0.0)
  def confidenceAttacking11   : Double = With.battles.globalAttack  .judgement.map(_.confidence11Total).getOrElse(0.0)
  def confidenceSlugging11    : Double = With.battles.globalSlug    .judgement.map(_.confidence11Total).getOrElse(0.0)
  def confidenceSkirmishing11 : Double = With.battles.globalSkirmish.judgement.map(_.confidence11Total).getOrElse(0.0)
  def confidenceDefending01   : Double = With.battles.globalDefend  .judgement.map(_.confidence01Total).getOrElse(0.0)
  def confidenceAttacking01   : Double = With.battles.globalAttack  .judgement.map(_.confidence01Total).getOrElse(0.0)
  def confidenceSlugging01    : Double = With.battles.globalSlug    .judgement.map(_.confidence01Total).getOrElse(0.0)
  def confidenceSkirmishing01 : Double = With.battles.globalSkirmish.judgement.map(_.confidence01Total).getOrElse(0.0)

  def attacking: Boolean = {
    With.tactics.attackSquad.units.nonEmpty
  }

  def enemyProximity  : Double = With.scouting.enemyProximity
  def ourProximity    : Double = With.scouting.ourProximity

  def gasCapsUntouched: Boolean = (
    ! With.blackboard.gasWorkerCeiling.isSet
    && ! With.blackboard.gasWorkerFloor.isSet
    && ! With.blackboard.gasLimitFloor.isSet
    && ! With.blackboard.gasLimitCeiling.isSet
    && ! With.blackboard.gasWorkerRatio.isSet
  )

  def employing(strategies: Strategy*): Boolean = strategies.exists(_())

  def onMap(map: StarCraftMap*): Boolean = map.exists(_())

  def starts: Int = With.geography.startLocations.size

  def enemies(matchers: UnitFilter*): Int =  With.units.countEnemy(IsAny(matchers: _*))

  /** Live-presence enemy count (review fix M7): alive AND
    * likelyStillThere under the matchers - tracker-presence counts
    * (enemies()) keep unseen-dead hulls (mutalisks that died in fog)
    * counting toward floors/stops indefinitely. Presence doctrine
    * (cannon floor, zealot stop, choke drop) reads THIS pool. */
  def liveEnemies(matchers: UnitFilter*): Int = {
    val any = IsAny(matchers: _*)
    With.units.enemy.count(e => e.alive && e.likelyStillThere && any(e))
  }

  def enemiesHave(matchers: UnitFilter*): Boolean = matchers.exists(With.units.existsEnemy(_))

  def enemiesComplete(matchers: UnitFilter*): Int = With.units.countEnemy(IsAll(IsComplete, IsAny(matchers: _*)))

  def enemiesCompleteFor(frames: Int, matchers: UnitFilter*): Int = With.units.countEnemy(IsAll(IsCompleteFor(frames), IsAny(matchers: _*)))

  def enemiesHaveComplete(matchers: UnitFilter*): Boolean = matchers.exists(m => With.units.existsEnemy(IsAll(IsComplete, m)))

  def enemiesEver(matchers: UnitFilter*): Boolean = {
    matchers.exists(With.units.existsEverEnemy(_))
  }

  def enemiesShown(unitClasses: UnitClass*): Int = unitClasses.view.map(With.unitsShown.allEnemies(_)).sum

  def enemyHasShown(unitClasses: UnitClass*): Boolean = unitClasses.exists(enemiesShown(_) > 0)

  def enemyHasTech(techs: Tech*): Boolean = techs.exists(t => With.enemies.exists(_.hasTech(t)))

  def enemyHasUpgrade(upgrade: Upgrade, level: Int = 1): Boolean = With.enemies.exists(_.getUpgradeLevel(upgrade) >= level)

  def enemyShownCloakedThreat: Boolean = (
    With.enemy.hasTech(Terran.WraithCloak) || enemyHasShown(
      Terran.SpiderMine,
      Protoss.Arbiter,
      Protoss.ArbiterTribunal,
      Protoss.DarkTemplar,
      Protoss.TemplarArchives,
      Zerg.LurkerEgg,
      Zerg.Lurker))

  /** Dark-Templar-likelihood kernel (pure flags for the suite):
    * a dtRush-shaped opening, shown Zealot Speed, or any shown
    * Templar-archive-side unit makes enemy DTs likely enough to
    * plan detection around. The BetaStar delay traced to the
    * timing read built on this flag flickering off - the flag
    * itself is deliberately narrow (early indicators only). */
  def darkTemplarLikely(dtRush: Boolean, zealotSpeedShown: Boolean, shownIndicators: Int): Boolean =
    dtRush || zealotSpeedShown || shownIndicators > 0

  def enemyDarkTemplarLikely: Boolean = darkTemplarLikely(
    With.fingerprints.dtRush(),
    enemyHasUpgrade(Protoss.ZealotSpeed),
    enemiesShown(Protoss.DarkTemplar, Protoss.HighTemplar, Protoss.Archon, Protoss.DarkArchon, Protoss.TemplarArchives, Protoss.ArbiterTribunal, Protoss.Arbiter)) ||
    enemyDarkTemplarSuspected

  /** Silence window (owner order 2026-12-23, BetaStar case; revised
    * 2026-12-24): at 4:20-4:30 in-game, a scouted enemy base whose
    * whole army is at most one Zealot, one Dragoon and three combat
    * units in total is spending its gateway turns on something else -
    * in PvP that something is Dark Templars (Citadel unseen because
    * the scout got blocked at the ramp). The 4:00 start and the
    * two-dragoon cap both fired on a normal early army (Andrew Smith
    * trace: dtSuspect from f5760 on a 1-base enemy, forge beside
    * robotics, army ruined) - earliest suspicion is now 4:20 and
    * only with at most one dragoon shown. The narrow indicator read
    * above stays narrow; this is the separate, time-boxed inference
    * for when no indicator can be seen. */
  val dtSilenceStartSeconds: Double = 260.0
  val dtSilenceEndSeconds: Double = 270.0

  /** Scout-recency window for the silence read, in frames (review
    * fix): a base scouted two-plus minutes ago says nothing about
    * current production - the scout that died at 2:00 must not
    * convict the enemy at 4:20 on stale counts. */
  val dtSilenceScoutWindowFrames: Int = Minutes(2)()

  /** DT-by-silence kernel (pure numbers for the suite).
    * enemyBasesSeen counts bases scouted inside the recency window;
    * army counts are live (likelyStillThere) at the seam. */
  def darkTemplarBySilence(
    gameSeconds: Double,
    enemyBasesSeen: Int,
    enemyZealots: Int,
    enemyDragoons: Int,
    enemyCombatUnits: Int,
    haveRoboticsFacility: Boolean = false): Boolean =
    gameSeconds >= dtSilenceStartSeconds && gameSeconds <= dtSilenceEndSeconds &&
      enemyBasesSeen > 0 &&
      enemyZealots <= 1 && enemyDragoons <= 1 && enemyCombatUnits <= 3 &&
      ! haveRoboticsFacility

  /** Silence-hold release line, in game seconds (8:00): after this
    * the inference is stale whatever else stands. */
  val dtSilenceReleaseSeconds: Double = 480.0

  /** Silence-hold release (pure flags for the suite): a shown DT
    * (indicators take over), a completed cannon (the backstop
    * stands), or the 8:00 expiry. */
  def dtSilenceReleases(dtShown: Boolean, cannonComplete: Boolean, gameSeconds: Double, roboticsReady: Boolean = false): Boolean =
    dtShown || cannonComplete || roboticsReady || gameSeconds >= dtSilenceReleaseSeconds

  /** Momentary silence read: Protoss enemy only - nobody else
    * makes Dark Templars. The window guard runs first (review
    * polish): the kernel's count arguments are eager, so without
    * it every frame outside 4:00-4:30 paid three full-pool counts
    * for a verdict the window had already decided. */
  private def dtSilenceMomentary: Boolean = {
    val gameSeconds = With.frame / 24.0
    gameSeconds >= dtSilenceStartSeconds && gameSeconds <= dtSilenceEndSeconds &&
      With.enemies.exists(_.isProtoss) && darkTemplarBySilence(
        gameSeconds = gameSeconds,
        enemyBasesSeen = With.geography.enemyBases.count(b =>
          With.framesSince(b.lastFrameScoutedByUs) <= dtSilenceScoutWindowFrames),
        enemyZealots = With.units.countEnemyP(e => e.isAny(Protoss.Zealot) && e.likelyStillThere),
        enemyDragoons = With.units.countEnemyP(e => e.isAny(Protoss.Dragoon) && e.likelyStillThere),
        enemyCombatUnits = With.units.countEnemyP(e => IsWarrior(e) && e.likelyStillThere),
        haveRoboticsFacility = With.units.ours.exists(u => u.alive && Protoss.RoboticsFacility(u)))
  }

  /** Live suspicion verdict, latched at the seam (one shared latch
    * in the companion, reset via Latches.resetAll): fires on the
    * momentary silence read inside the window, releases per
    * dtSilenceReleases - so every reader (likely-fold, boards,
    * PvPIdeas precaution) shares the same hold instead of the
    * suspicion expiring unread at 4:30. */
  def enemyDarkTemplarSuspected: Boolean = {
    // Per-frame memo (review fix): this folds into
    // enemyDarkTemplarLikely at dozens of per-frame call sites, and
    // the momentary read is three full-pool counts plus a cannon
    // scan - rolled once per frame in the companion instead.
    if (MacroCounting.suspectedFrame != With.frame) {
      MacroCounting.suspectedFrame = With.frame
      // Release scans run only while the latch actually holds
      // (review fix): an unheld latch with no momentary fire is
      // already false, and evaluating dtShown/cannonComplete every
      // frame bought nothing.
      val momentary = dtSilenceMomentary
      MacroCounting.suspectedVerdict =
        if (momentary) MacroCounting.dtSilenceLatch(0, fires = true, releases = false)
        else if (MacroCounting.dtSilenceLatch.peek(0)) MacroCounting.dtSilenceLatch(0,
          fires = false,
          releases = dtSilenceReleases(
            dtShown = enemiesShown(Protoss.DarkTemplar) > 0,
            cannonComplete = With.units.ours.exists(u => u.complete && Protoss.PhotonCannon(u)),
            gameSeconds = With.frame / 24.0,
            roboticsReady = With.units.ours.exists(u => u.alive && Protoss.RoboticsFacility(u))))
        else false
    }
    MacroCounting.suspectedVerdict
  }

  def enemyRobo: Boolean = {
    enemyHasShown(Protoss.RoboticsFacility, Protoss.RoboticsSupportBay, Protoss.Observatory, Protoss.Shuttle, Protoss.Reaver, Protoss.Observer)
  }

  def enemyLurkersLikely: Boolean = {
    enemyHasShown(Zerg.Lurker, Zerg.LurkerEgg) || (With.self.isTerran && enemyHasShown(Zerg.Hydralisk, Zerg.HydraliskDen) && enemyHasShown(Zerg.Lair, Zerg.Hive, Zerg.Spire, Zerg.Mutalisk))
  }

  /** Lurker-capable infrastructure (pure flags for the suite,
    * owner order 2026-12-30): a shown Lair + Hydralisk Den can
    * field lurkers whether or not one was ever seen - capability,
    * not first sighting, arms the observatory floor. */
  def lurkerCapableThreat(hasLair: Boolean, hasHydraliskDen: Boolean): Boolean =
    hasLair && hasHydraliskDen

  /** Observatory floor line, in supply used (owner order
    * 2026-12-28): past one hundred supply a known cloaked threat
    * (lurkers likely/shown, or enemy Dark Templars shown) always
    * unlocks the Observatory and its Observers in every Protoss
    * plan - detection is infrastructure, not a tech choice. */
  val observatoryFloorSupply: Int = 100

  /** Observatory-due kernel (pure numbers for the suite): supply
    * strictly past the line, a cloaked threat known, and no
    * Observatory currently standing. */
  def observatoryDue(supplyUsed200: Int, enemyCloakedThreat: Boolean, haveObservatory: Boolean): Boolean =
    supplyUsed200 > observatoryFloorSupply && enemyCloakedThreat && ! haveObservatory

  /** Observer cap supply line, in supply used (owner order
    * 2026-12-30): at/above this late supply the cap lifts even
    * with nothing cloaked shown (map vision is worth hulls). */
  val observerCapSupply: Int = 120

  /** PvP early observer cap lines (owner order 2027-01-01):
    * supply ceiling and shown-Dark-Templar ceiling for the
    * one-Observer cap below. */
  val pvpObserverCapMaxSupply: Int = 90
  val pvpObserverCapMaxDarkTemplars: Int = 2

  /** Observer pump cap (pure numbers for the suite): with no
    * shown invisible threat below the cap supply, at most one
    * Observer however many were requested - a second preventive
    * Observer is 100 gas for a guess. Shown cloaked threat
    * (enemyShownCloakedThreat set) or late supply lifts it.
    * PvP early cap (owner order 2027-01-01): against Protoss
    * at supply <= 90 with at most two shown Dark Templars,
    * never more than one Observer at a time either - the
    * shown-threat lift does not apply inside that window. */
  def observerPumpCapMaximum(supplyUsed200: Int, enemyInvisibleShown: Boolean, requestedMaximum: Int,
                             enemyIsProtoss: Boolean = false, enemyDarkTemplarCount: Int = Int.MaxValue): Int = {
    val baseCap =
      if ( ! enemyInvisibleShown && supplyUsed200 < observerCapSupply) math.min(requestedMaximum, 1)
      else requestedMaximum
    if (enemyIsProtoss && supplyUsed200 <= pvpObserverCapMaxSupply &&
      enemyDarkTemplarCount <= pvpObserverCapMaxDarkTemplars) math.min(baseCap, 1)
    else baseCap
  }

  /** Carrier-to-dragoon ratio line (owner order 2026-12-31):
    * live Carriers never outgrow two per three live Dragoons. */
  val carrierDragoonRatioNumerator: Int = 2
  val carrierDragoonRatioDenominator: Int = 3

  /** Carrier pump cap (pure numbers for the suite): the desired
    * total of complete Carriers is capped at two-thirds of the
    * fielded Dragoon count (floor; the seam feeds extant -
    * complete plus in-training - so a carrier transition never
    * deadlocks on dragoons still warping in), however many
    * were requested. */
  def carrierPumpCapMaximum(dragoonsCount: Int, requestedMaximum: Int): Int =
    math.min(requestedMaximum, math.max(0, dragoonsCount) * carrierDragoonRatioNumerator / carrierDragoonRatioDenominator)

  /** Lifetime worker line (owner order 2026-12-31): never more
    * than this many workers completed in a whole game (the
    * starting roster counts - it is part of the sixty-five). */
  val maximumWorkersEver: Int = 65

  /** Worker pump cap (pure numbers for the suite): the desired
    * live total is the smaller of the request and what the
    * lifetime budget still allows - live workers plus the
    * unspent completions (65 minus ever-complete, floored at
    * zero) - and never above the lifetime line itself, so a
    * roster already past it (a UMS start) never grows further
    * and dead workers are not replaced past the budget. */
  def workerPumpCapMaximum(requestedMaximum: Int, workersEverComplete: Int, workersLiveComplete: Int): Int =
    // Over-cap rosters (a UMS start past the line) read as a
    // flat live cap instead of ratcheting down with deaths.
    if (workersEverComplete > maximumWorkersEver) math.min(requestedMaximum, maximumWorkersEver)
    else math.min(
      requestedMaximum,
      math.min(
        maximumWorkersEver,
        workersLiveComplete + math.max(0, maximumWorkersEver - workersEverComplete)))

  // PvP observer-cap lift latch (review fix): once supply
  // passes the PvP window or a third Dark Templar has shown,
  // the one-Observer cap stays lifted for the rest of the
  // game instead of strobing with the live DT count.
  private val pvpObserverLiftLatch = new Latch

  /** Production-cap seam (owner orders 2026-12-31, review
    * fixes 2027-01-01): caps a desired total for the gated
    * classes - Observers by the observer caps (general +
    * latched PvP window), Carriers by the dragoon ratio
    * (extant count; UMS-exempt - preset compositions are not
    * macro transitions), workers (any race) by the lifetime
    * line on the monotonic ProductionHistory ledger (morph-
    * consumed drones keep eating budget) - and passes every
    * other class through untouched. Applied at every
    * production entry (Pump, MacroActions.get, BuildOnce) so
    * one-off requests cannot bypass the pumps. */
  def productionCappedQuantity(unitClass: UnitClass, requestedQuantity: Int): Int =
    if (unitClass == Protoss.Observer) {
      val supply = With.self.supplyUsed200
      val dtCount = With.units.enemy.count(e =>
        e.alive && e.likelyStillThere && Protoss.DarkTemplar(e))
      val lifted = pvpObserverLiftLatch(0,
        fires = supply > pvpObserverCapMaxSupply || dtCount > pvpObserverCapMaxDarkTemplars,
        releases = false,
        initial = false)
      if (lifted) observerPumpCapMaximum(supply, enemyShownCloakedThreat, requestedQuantity)
      else observerPumpCapMaximum(
        supply, enemyShownCloakedThreat, requestedQuantity,
        enemyIsProtoss = With.enemies.exists(_.isProtoss),
        enemyDarkTemplarCount = dtCount)
    }
    else if (unitClass == Protoss.Carrier) {
      if (With.umsMode) requestedQuantity
      else carrierPumpCapMaximum(With.macroCounts.oursExtant(Protoss.Dragoon), requestedQuantity)
    }
    else if (unitClass.isWorker)
      workerPumpCapMaximum(requestedQuantity, With.productionHistory.doneAllTime(unitClass), unitsComplete(unitClass))
    else requestedQuantity

  def enemyHydralisksLikely: Boolean = {
    enemyHasShown(Zerg.Hydralisk, Zerg.HydraliskDen)
  }

  def enemyMutalisksLikely: Boolean = {
    enemyHasShown(Zerg.Mutalisk, Zerg.Spire) || (enemyHasShown(Zerg.Lair) && ! enemyHasShown(Zerg.Hydralisk, Zerg.HydraliskDen, Zerg.Lurker, Zerg.LurkerEgg))
  }

  /** Gas line for the mutalisk zealot stop (owner order
    * 2026-12-23): above this banked gas, zealot pumps stop on a
    * mutalisk transition - dragoons/corsairs take the gates. */
  val mutaliskZealotStopGas: Int = 150

  /** Zealot-stop kernel (pure flags for the suite): keyed on the
    * LIVE mutalisk count at the mutalisk-tier-one line below -
    * deliberately NOT the cannon floor's air-harass tiers (which
    * start at a single anti-ground flier): zealots stop only when
    * the enemy is actually massing mutalisks, while the
    * ever-shown likely-flag would gate them forever after one
    * scouted spire, whatever the Zerg actually built. */
  def stopsZealotProduction(isZealot: Boolean, enemyMutaliskCount: Int, gas: Int): Boolean =
    isZealot && enemyMutaliskCount >= mutaliskTierOneCount && gas > mutaliskZealotStopGas

  /** Mutalisk-count tiers for base cannon minimums (owner order
    * 2026-12-23): at/above tier one every base holds a cannon. */
  val mutaliskTierOneCount: Int = 2

  /** Air-harass tiers for base cannon minimums (owner order
    * 2026-12-23): one to three anti-ground air units -> one cannon
    * per base, four to six -> two, seven or more -> three. The
    * mutalisk tiers above stay as the zealot-stop's own lines. */
  val airHarassTierOneCount: Int = 1
  val airHarassTierTwoCount: Int = 4
  val airHarassTierThreeCount: Int = 7

  /** Minimum photon cannons per base (pure kernel for the suite):
    * the floor anti-air defense requests build up to, keyed on the
    * live count of enemy air units that can shoot ground workers
    * (mutalisks, wraiths, corsairs, scouts, carriers - not air-only
    * or weaponless fliers). Future criteria (harass history,
    * supply used) enter here as more inputs - the minimum is the
    * max over criteria. */
  def minimumCannonsPerBase(enemyAirAntiGround: Int): Int =
    if (enemyAirAntiGround >= airHarassTierThreeCount) 3
    else if (enemyAirAntiGround >= airHarassTierTwoCount) 2
    else if (enemyAirAntiGround >= airHarassTierOneCount) 1
    else 0

  /** Live enemy air units that can shoot ground workers (count seam):
    * presence-based (the floor starts building on first sighting,
    * before workers take damage) over the likelyStillThere pool
    * (review fix M7: unseen-dead air must not hold the floor up). */
  def enemyAirAntiGroundCount: Int =
    With.units.enemy.count(e => e.alive && e.likelyStillThere && e.unitClass.isFlyer && e.unitClass.attacksGround)

  /** Enemy vultures (count seam, owner order 2026-12-27): the
    * alive remembered pool, NOT likelyStillThere - the expansion
    * cannon floor arms "from sighting on" (owner order), so two
    * vultures scouted once and then lost to fog keep the floor
    * armed instead of flickering off after ~10 unseen seconds.
    * Ghost cost accepted: vultures killed unseen stay counted
    * until evidenced - the floor is cheap insurance either way. */
  def enemyVultureCount: Int =
    With.units.enemy.count(e => e.alive && Terran.Vulture(e))

  /** Workers lost so far (seam): ever-completed workers minus
    * workers alive now. Read for Protoss only (probes never morph
    * away - a Zerg drone consumed by a building would count as
    * lost), and only the base-defense floor reads it. */
  def workersLost: Int =
    math.max(0, unitsEverComplete(IsWorker) - unitsComplete(IsWorker))

  /** Rich-bank cannon floor line, in minerals (owner order
    * 2026-12-26): past two thousand banked minerals idle wealth
    * becomes static defense - every base still holding minerals
    * holds at least three photon cannons. */
  val richCannonMinerals: Int = 2000

  /** Harass cannon cap (owner order 2026-12-26): a mutalisk/vulture
    * harassment proofing adds one cannon over the completed count,
    * capped at three per base. */
  val harassCannonCap: Int = 3

  /** Harass memory window, in frames (ten seconds): damage this
    * recent near an expansion counts as under attack. */
  val harassWindowFrames: Int = 240

  /** Harass read (pure flags for the suite): mutalisk/vulture
    * presence near a base AND recent damage there - presence alone
    * is the air tiers' job; damage alone could be anything. */
  def harassedRecentlyApplies(harassersNearBase: Int, damagedRecentlyNearBase: Boolean): Boolean =
    harassersNearBase > 0 && damagedRecentlyNearBase

  /** Vulture-expansion defense lines (owner order 2026-12-27):
    * against a Terran fielding more than one vulture every base -
    * main, natural, expansions still under construction - holds
    * at least one photon cannon from the moment the count is
    * sighted, before any worker takes damage. Separate standalone
    * line (same order): once at least two of our workers are dead
    * (lifetime ever-completed minus alive at the seam - any cause,
    * no decay), every base floors at two cannons, natural included,
    * whether or not vultures are currently fielded. */
  val vultureCannonThreshold: Int = 1
  val vultureCannonFloor: Int = 1
  val workerLossCannonThreshold: Int = 2
  val workerLossCannonFloor: Int = 2

  /** Vulture/worker-loss cannon floor (pure numbers for the
    * suite): max of the vulture-presence cannon and the
    * proven-loss pair. The Terran race gate lives at the seam
    * (workersLost is zeroed against non-Terran enemies there);
    * vultures themselves only exist on Terran. */
  def vultureDefenseFloor(enemyVultures: Int, workersLost: Int): Int =
    math.max(
      if (enemyVultures > vultureCannonThreshold) vultureCannonFloor else 0,
      if (workersLost >= workerLossCannonThreshold) workerLossCannonFloor else 0)

  /** Per-base cannon target (pure numbers for the suite): the max
    * of the air-tier minimum, the rich-bank floor (three at every
    * base still holding minerals), the harass proofing
    * (completed cannons + 1, capped at three) when harassment
    * recently hit, and the vulture/worker-loss floor (owner order
    * 2026-12-27). */
  /** Hard per-base cannon ceiling (owner order 2026-12-26): no
    * base holds more than five photon cannons in total, whatever
    * the stacked criteria or plan requests say. */
  val maxCannonsPerBase: Int = 5

  /** Base-defense cannon spacing (owner order 2026-12-30): two
    * cannons protecting one base stand at least this many tiles
    * apart (true center distance), so their coverage does not
    * fold onto the same patch - the HaoPan/Frames pair built
    * five tiles apart against vultures guarded one spot twice. */
  val cannonSpacingTiles: Double = 5.5

  /** Remaining cannon slots at a base (pure count for the suite):
    * existing counts every physical cannon (complete or not). */
  def cannonSlotsLeft(existingCannons: Int): Int =
    math.max(0, maxCannonsPerBase - existingCannons)

  /** Desired-TOTAL clamp for MacroSim requests (pure numbers for
    * the suite; review fix 2026-12-26): MacroSim quantity is a
    * desired total diffed against accepted existing, so the cap
    * clamps the TOTAL - min(desired, max(cap, existing)) - never
    * the slots left. Clamping to slots left ordered one cannon
    * when six were wanted over two standing, and none ever when
    * three stood and four were wanted. Existing over the cap
    * passes through untouched (diff stays non-positive, no new
    * orders). Physical count at the base stands in for accepted
    * existing at the clamp seams (their queries are base-scoped);
    * same-tick stacked requests can still overshoot within one
    * tick - MacroSim scheduled-step accounting is the hard wall. */
  def cannonTotalClamped(desiredTotal: Int, existingCannons: Int): Int =
    math.min(desiredTotal, math.max(maxCannonsPerBase, existingCannons))

  /** Lurker cannon demand (owner order 2026-12-29, folded into
    * the single cannon decider - review fix: a second demand
    * decider beside this floor double-ordered same-tick). Any
    * lurker presence threatening the base wants one cannon;
    * three-plus wants the pair. */
  def lurkerCannonsWanted(detectedLurkers: Int): Int =
    if (detectedLurkers <= 0) 0
    else if (detectedLurkers >= lurkerPairThreshold) 2
    else 1

  /** Lurker field size at which the second cannon is owed. */
  val lurkerPairThreshold: Int = 3

  def cannonTargetForBase(airMinimum: Int, minerals: Int, baseHasMinerals: Boolean,
                          harassedRecently: Boolean, completedCannons: Int,
                          enemyVultures: Int = 0, workersLost: Int = 0,
                          lurkersThreateningBase: Int = 0): Int = {
    val richFloor = if (minerals > richCannonMinerals && baseHasMinerals) 3 else 0
    val harassFloor = if (harassedRecently) math.min(harassCannonCap, completedCannons + 1) else 0
    val vultureFloor = vultureDefenseFloor(enemyVultures, workersLost)
    val lurkerFloor = lurkerCannonsWanted(lurkersThreateningBase)
    math.min(maxCannonsPerBase, math.max(math.max(math.max(math.max(airMinimum, richFloor), harassFloor), vultureFloor), lurkerFloor))
  }

  /** Natural-base cannon cap supply line, in supply used
    * (owner order 2026-12-30): below this supply the natural
    * holds at most one cannon however the floor computed. */
  val naturalCannonCapSupply: Int = 120

  /** Natural cannon cap (pure numbers for the suite): at the
    * natural base below the cap supply, the requested target
    * clamps to one; everywhere else and at/above the line the
    * request stands. (HaoPan match: two cannons at the natural
    * for vulture defense well before they were worth it.) */
  def naturalCannonTargetCap(isNaturalBase: Boolean, supplyUsed200: Int, requestedTarget: Int): Int =
    if (isNaturalBase && supplyUsed200 < naturalCannonCapSupply) math.min(requestedTarget, 1)
    else requestedTarget

  /** Banked-minerals expansion fallback lines (owner order
    * 2026-12-23, Crona game: 200 supply, 2000 minerals, three
    * bases with one mined out). */
  val expansionMineralBank: Int = 650
  val expansionBaseCap: Int = 5

  /** Expansion fallback kernel (pure numbers for the suite):
    * minerals banked past the line while under the base cap means
    * take the next base - idle minerals are a missed expansion. */
  def expansionFallbackApplies(minerals: Int, bases: Int): Boolean =
    minerals > expansionMineralBank && bases < expansionBaseCap

  /** Bank-floor production lines (owner order 2026-12-24): past
    * these banks the gateways never idle, whatever the plan's
    * composition caps say - ratio targets are not production
    * stops (MadMixT incident: 142 supply, ~2000 minerals banked,
    * idle gateways while Carrier requests starved the sim). */
  val bankFloorMinerals: Int = 600
  val bankFloorGas: Int = 200

  /** Zealot floor kernel (pure minerals for the suite). */
  def bankFloorZealots(minerals: Int): Boolean =
    minerals > bankFloorMinerals

  /** Dragoon floor kernel (pure resources for the suite): dragoons
    * also flow once gas banks past its line - dragoon preferred,
    * the pair of pumps drifts toward a 50/50 mix. */
  def bankFloorDragoons(minerals: Int, gas: Int): Boolean =
    minerals > bankFloorMinerals && gas >= bankFloorGas

  /** Banked-research lines (owner order 2026-12-31): strictly
    * past these banks, every technology line for unit classes
    * we actually field gets researched (GameplanImperative
    * .researchWhenBanked) - a rich bank should not sit on
    * unresearched upgrades its own army uses. */
  val bankedResearchMinerals: Int = 700
  val bankedResearchGas: Int = 600

  /** Banked-research kernel (pure numbers for the suite). */
  def bankedResearchApplies(minerals: Int, gas: Int): Boolean =
    minerals > bankedResearchMinerals && gas > bankedResearchGas

  def enemyCarriersLikely: Boolean = {
    enemyHasShown(Protoss.Carrier, Protoss.Interceptor, Protoss.FleetBeacon) || enemyHasUpgrade(Protoss.CarrierCapacity)
  }

  def enemyArbitersLikely: Boolean = {
    enemyHasShown(Protoss.Arbiter, Protoss.ArbiterTribunal) ||
      (enemyHasShown(Protoss.Stargate)&& enemyHasShown(Protoss.DarkTemplar, Protoss.HighTemplar, Protoss.Archon, Protoss.DarkArchon, Protoss.TemplarArchives))
  }

  def scoutCleared: Boolean = {
    With.scouting.enemyScouts().isEmpty || (
      With.scouting.enemyScouts().forall( ! _.likelyStillThere)
      && With.scouting.zonesToLookForEnemyScouts().forall(_.tiles.forall(_.explored)))
  }

  def enemyBases: Int = With.geography.enemyBases.size
  def enemyMiningBases: Int = With.geography.enemyBases.count(isMiningBase)
  def foundEnemyBase        : Boolean = enemyBases > 0
  def enemyNaturalConfirmed : Boolean = With.geography.enemyBases.exists(b => b.naturalOf.isDefined && b.townHall.isDefined)
  def enemyCrossSpawn       : Boolean = With.scouting.enemyMain.exists(_.isCross)

  def enemyIs(race: Race): Boolean = With.enemies.exists(_.raceCurrent == race)
  def enemyIsTerran   : Boolean = enemyIs(Race.Terran)
  def enemyIsProtoss  : Boolean = enemyIs(Race.Protoss)
  def enemyIsZerg     : Boolean = enemyIs(Race.Zerg)
  def enemyIsRandom   : Boolean = enemyIs(Race.Unknown)
  def enemyRaceKnown  : Boolean = enemyIsTerran || enemyIsProtoss || enemyIsZerg
  def enemyStrategy(fingerprints: Fingerprint*): Boolean = fingerprints.exists(_())

  def enemyRecentStrategy(fingerprints: Fingerprint*): Boolean = {
    enemyStrategy(fingerprints: _*) || fingerprints.exists(With.strategy.enemyRecentFingerprints.contains)
  }

  def trackRecordLacks(fingerprints: Fingerprint*): Boolean = {
    gamesAgainst >= With.configuration.recentFingerprints && ! enemyRecentStrategy(fingerprints: _*)
  }

  def gamesAgainst: Int = With.history.gamesVsEnemies.size
}

/** Shared macro-counting state: one latch for every trait instance
  * (MacroFacts singleton and each plan object), reset per game via
  * Latches.resetAll (CherryVis.initialize). */
object MacroCounting {

  val dtSilenceLatch = new Latch

  // Per-frame memo roll for enemyDarkTemplarSuspected (trait
  // instances share it; reset per game from CherryVis.initialize
  // because frame numbers restart).
  var suspectedFrame: Int = Int.MinValue
  var suspectedVerdict: Boolean = false

  def resetMemo(): Unit = {
    suspectedFrame = Int.MinValue
    suspectedVerdict = false
  }
}