package Micro.Targeting

import Information.Battles.Army
import Lifecycle.With
import Mathematics.Maff
import Micro.Targeting.FiltersRequired.{TargetFilterAntiAir, TargetFilterCanAttack, TargetFilterEnemy, TargetFilterFocus, TargetFilterGroundPath, TargetFilterMissing, TargetFilterOverlord, TargetFilterReaver, TargetFilterRush, TargetFilterScourge, TargetFilterStayCloaked, TargetFilterType, TargetFilterVsTank, TargetFilterVulture, TargetFilterWallBust}
import Micro.Targeting.FiltersSituational.TargetFilterWhitelist
import Micro.Actions.Protoss.BeDarkTemplar
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets
import Utilities.{?, Latch}

object Target {

  val defaultFilters: Vector[TargetFilter] = Vector(
    TargetFilterEnemy,
    TargetFilterCanAttack,
    TargetFilterMissing,
    TargetFilterOverlord,
    TargetFilterType,
    TargetFilterFocus,
    TargetFilterStayCloaked,
    TargetFilterScourge,
    TargetFilterAntiAir,
    TargetFilterReaver,
    TargetFilterRush,
    TargetFilterVulture,
    TargetFilterVsTank,
    // Last on purpose: the region-path read is the priciest legal()
    // here, so cheap filters pass first and only survivors pay it.
    TargetFilterGroundPath)

  def choose(attacker: FriendlyUnitInfo, required: TargetFilter*): Option[UnitInfo] = {
    attacker.agent.toAttack = best(attacker, required: _*)
    attacker.agent.toAttack
  }

  /** Point-blank anti-ground defense radius, in edge tiles (owner
    * order 2026-12-22, widened 2026-12-23): an enemy anti-ground
    * building this close outranks workers and distant combat. */
  val pointBlankDefenseTiles: Double = 2.0

  /** Point-blank defense kernel (pure numbers for the suite). */
  def pointBlankDefense(distPx: Double, isPointBlankDefense: Boolean): Boolean =
    isPointBlankDefense && distPx <= pointBlankDefenseTiles * 32.0

  /** Melee combat-before-worker gate (pure flags/numbers
    * for the suite, owner order 2027-01-01): a melee attacker
    * designates a warrior inside sight ahead of a worker -
    * workers are designated only inside weapon range (the
    * strata above own those) or with no warrior near. */
  def meleeCombatBeforeWorkerApplies(isMelee: Boolean, workerInWeaponRange: Boolean, nearestWarriorEdgePx: Double, sightPx: Double): Boolean =
    isMelee && ! workerInWeaponRange && nearestWarriorEdgePx <= sightPx

  /** Dragoon air-priority HP line (owner order 2026-12-30):
    * at/above this total HP (HP+shields) air targets outrank
    * every ground stratum. */
  val dragoonAirPriorityMinTotalHp: Int = 40

  /** Dragoon air-priority band bonus, in pixels: half a tile
    * past weapon range (minimally out-of-range air still wins
    * the designation - the approach closes the last pixels). */
  val dragoonAirPriorityBonusPx: Double = 16.0

  /** Dragoon air-priority kernel (pure flags for the suite):
    * healthy dragoon, air target outside the excluded set
    * (Interceptor/Overlord), edge distance inside weapon
    * range + the half-tile bonus. */
  def dragoonAirPriorityApplies(isDragoon: Boolean, totalHp: Int, isAir: Boolean, isExcludedAir: Boolean, edgeDistPx: Double, rangePx: Double): Boolean =
    isDragoon && totalHp >= dragoonAirPriorityMinTotalHp && isAir && ! isExcludedAir &&
      edgeDistPx <= rangePx + dragoonAirPriorityBonusPx

  /** Zealot static band (owner order 2026-12-31): zealot
    * designation prefers enemy static defense - Sunken Colony,
    * Photon Cannon, Creep Colony (unfinished included) -
    * over workers, unless a worker is already inside weapon
    * range (that swing is taken now by the in-range strata). */
  /** Weak-army static ban lines (owner order 2026-12-31):
    * reliable ASU at most this AND local combatEval at most
    * the eval line - zealots do not suicide into static
    * defense on a losing line (mass-death traces). */
  val zealotStaticBanMaxArmyStrengthUnits: Double = 130.0
  val zealotStaticBanMaxCombatEval: Double = 3.0

  /** Weak-army static ban kernel (pure numbers for the suite). */
  def zealotStaticBanApplies(armyStrengthUnits: Double, combatEval: Double): Boolean =
    armyStrengthUnits <= zealotStaticBanMaxArmyStrengthUnits &&
      combatEval <= zealotStaticBanMaxCombatEval

  /** Dragoon-share line for the static contain (owner order
    * 2026-12-31): at or past this share of combat units the
    * pack contains statics (dragoons shell, blades screen);
    * below it weak zealots retreat from the standoff band.
    * Read by FightOrFlee.staticStandoffApplies. */
  val zealotStaticRetreatDragoonShare: Double = 0.40

  /** Ban exit lines (review fix): the latched ban releases
    * at ASU 145+ or local eval 3.5+ - hovering at the enter
    * lines cannot strobe designation frame-to-frame. */
  val zealotStaticBanExitArmyStrengthUnits: Double = 145.0
  val zealotStaticBanExitCombatEval: Double = 3.5

  /** Ban exit kernel (pure numbers for the suite). */
  def zealotStaticBanExitApplies(armyStrengthUnits: Double, combatEval: Double): Boolean =
    armyStrengthUnits >= zealotStaticBanExitArmyStrengthUnits ||
      combatEval >= zealotStaticBanExitCombatEval

  private val zealotStaticBanLatch = new Latch

  /** Latched ban verdict (seam): enter at the ban lines,
    * release past the exit band - one state per zealot,
    * auto-reset per game (Latches). */
  def zealotStaticBanned(unit: FriendlyUnitInfo): Boolean = {
    val asu = Army.strengthUnitsReliable
    val evaluation = unit.combatEval()
    zealotStaticBanLatch(unit.id,
      fires = zealotStaticBanApplies(asu, evaluation),
      releases = zealotStaticBanExitApplies(asu, evaluation),
      initial = false)
  }

  def zealotStaticBandApplies(isZealot: Boolean, isPriorityStatic: Boolean, workerInRange: Boolean, banned: Boolean): Boolean =
    isZealot && isPriorityStatic && ! workerInRange && ! banned

  /** Static-ban interrupt kernel (pure flags for the suite):
    * a zealot already shelling a priority static drops it
    * while the weak-army ban reads. */
  def zealotStaticBanInterruptApplies(isZealot: Boolean, currentTargetIsPriorityStatic: Boolean, banned: Boolean, shouldFight: Boolean, committedToStatic: Boolean): Boolean =
    isZealot && currentTargetIsPriorityStatic && banned && shouldFight && ! committedToStatic

  /** Zealot building interrupt (owner order 2026-12-31): a
    * fighting zealot shelling a building re-picks when an
    * enemy combat unit reaches its blades - the duel outranks
    * masonry. Non-fighting hulls never re-pick (the flee
    * hijack the no-re-pick rule exists for). */
  def zealotBuildingInterruptApplies(isZealot: Boolean, shouldFight: Boolean, currentTargetIsBuilding: Boolean, combatUnitInRange: Boolean): Boolean =
    isZealot && shouldFight && currentTargetIsBuilding && combatUnitInRange

  /** Zealot static band (seam): priority statics (any
    * completion state) from the pool, suppressed while a
    * worker stands in swing range. */
  private def isPriorityStatic(t: UnitInfo): Boolean =
    t.isAny(Zerg.SunkenColony, Protoss.PhotonCannon, Zerg.CreepColony)

  /** Ban pool exclusion (review fix): a banned zealot's pools
    * drop priority statics entirely - the band gate alone
    * loses to close-defense/assigned strata above it, making
    * the ban inert at point-blank where it matters most. */
  private def withoutBannedStatics(attacker: FriendlyUnitInfo, pool: Seq[UnitInfo]): Seq[UnitInfo] =
    if (Protoss.Zealot(attacker) && zealotStaticBanned(attacker))
      pool.filterNot(isPriorityStatic)
    else pool

  private def zealotStaticBand(attacker: FriendlyUnitInfo, pool: Iterable[UnitInfo]): Seq[UnitInfo] = {
    val workerInRange = pool.exists(t => t.isWorker && attacker.inRangeToAttack(t))
    val banned = Protoss.Zealot(attacker) && zealotStaticBanned(attacker)
    pool.filter(t => zealotStaticBandApplies(
      isZealot = Protoss.Zealot(attacker),
      isPriorityStatic = isPriorityStatic(t),
      workerInRange = workerInRange,
      banned = banned)).toSeq
  }

  /** Dragoon air band (seam): tracked enemies passing the
    * kernel for this attacker (excluded air = Interceptor /
    * Overlord, owned by their own filters). */
  private def dragoonAirBand(attacker: FriendlyUnitInfo, pool: Iterable[UnitInfo]): Seq[UnitInfo] =
    pool.filter(t => dragoonAirPriorityApplies(
      isDragoon = Protoss.Dragoon(attacker),
      totalHp = attacker.totalHp,
      isAir = t.flying,
      isExcludedAir = Protoss.Interceptor(t) || Zerg.Overlord(t),
      edgeDistPx = attacker.pixelDistanceEdge(t),
      rangePx = attacker.pixelRangeAgainst(t))).toSeq

  /** Point-blank threat classes (pure class kernel for the suite):
    * buildings that threaten this attacker's altitude - ground
    * attackers fear anti-ground buildings (colonies included), air
    * attackers fear anti-air buildings (photon cannons both). */
  def isPointBlankThreat(unitClass: UnitClass, attackerFlying: Boolean): Boolean =
    if (attackerFlying) unitClass.isBuilding && unitClass.attacksAir
    else unitClass.isAntiGroundDefense

  private def hasCombatPriority(unit: UnitInfo): Boolean = {
    unit.unitClass.attacksOrCastsOrDetectsOrTransports
  }

  /** Building stickiness radius, in edge tiles (owner order
    * 2026-12-23): inside it, a building target stands. */
  val buildingStickinessTiles: Double = 15.0

  /** Stickiness kernel (pure flags for the suite): a previous enemy
    * building target that is still valid, hittable and within the
    * stickiness radius stands while no enemy combat unit or
    * anti-ground defense is near. Seam arguments are by-name so
    * scans run only while cheaper terms keep passing. */
  def buildingStickinessApplies(
    isBuilding: Boolean,
    isEnemy: Boolean,
    valid: => Boolean,
    canAttack: => Boolean,
    targetWithinRadius: => Boolean,
    combatNear: => Boolean): Boolean =
    isBuilding && isEnemy && valid && canAttack && targetWithinRadius && ! combatNear

  /** Previous building target to keep (seam): last frame's building
    * stands over fresh re-picks while nothing that can hit this
    * attacker is within fifteen tiles - stop flip-flopping between
    * two buildings (base vs extractor) and just kill one. The
    * sticky target itself never releases the stick, enemy workers
    * do not count as combat near, and an explicit non-building
    * intent target (or a loaded hull, or canFight off) wins over
    * the stick (owner calls 2026-12-23). */
  def stickyBuilding(attacker: FriendlyUnitInfo, previous: Option[UnitInfo]): Option[UnitInfo] = {
    val intentWins = attacker.loaded || ! attacker.intent.canFight ||
      attacker.intent.toAttack.exists(t => ! t.unitClass.isBuilding)
    if (intentWins) None
    else previous.filter(p => buildingStickinessApplies(
      isBuilding = p.unitClass.isBuilding,
      isEnemy = p.isEnemy,
      valid = AliveEnemyTargets.isValidTargetFor(attacker, p),
      canAttack = attacker.canAttack(p),
      targetWithinRadius = attacker.pixelDistanceEdge(p) <= buildingStickinessTiles * 32.0,
      combatNear = threatNearWithin(attacker, p)))
  }

  // Threat-near scan: one caller per hull per frame (Agent.execute),
  // so no memoization - the by-name kernel short-circuits behind the
  // cheap flags first.
  private def threatNearWithin(attacker: FriendlyUnitInfo, stickyTarget: UnitInfo): Boolean =
    attacker.matchups.enemies.exists(e =>
      e.id != stickyTarget.id && e.alive && ! e.isWorker
        && AliveEnemyTargets.isValidTargetFor(attacker, e)
        && e.canAttack(attacker)
        && attacker.pixelDistanceEdge(e) <= buildingStickinessTiles * 32.0)
  private def acceleratesDemise(attacker: UnitInfo, target: UnitInfo): Boolean = {
    target.doomFrameAbsolute > With.frame + attacker.framesToConnectDamage(target) + 24
  }

  def defaultTargets(attacker: FriendlyUnitInfo, filters: TargetFilter*): (Boolean, Seq[UnitInfo]) = {
    val assigned0     = attacker.targetsAssigned.getOrElse(Seq.empty).filter(t => AliveEnemyTargets.isValidTargetFor(attacker, t))
    val matchups0     = attacker.matchups.targets.filter(t => AliveEnemyTargets.isValidTargetFor(attacker, t))
    val assigned      = withoutBannedStatics(attacker, assigned0)
    val matchups      = withoutBannedStatics(attacker, matchups0)
    val engaged       = attacker.team.exists(_.engagedUpon)
    val closeDefense  = matchups.filter(t => pointBlankDefense(attacker.pixelDistanceEdge(t).toDouble, isPointBlankThreat(t.unitClass, attacker.flying)))
    val targetInRange = attacker.matchups.targetsInRange.exists(hasCombatPriority) || closeDefense.exists(attacker.inRangeToAttack)
    val allFilters    = filtersRequired(attacker) ++ filters
    val strataUnfilteredInRange = ?(
      targetInRange,
      Seq(
        // Mirrors best(): point-blank accel, combat accel, combat, point-blank.
        (true, closeDefense.view.filter(attacker.inRangeToAttack).filter(acceleratesDemise(attacker, _))),
        (true, assigned.view.filter(hasCombatPriority).filter(attacker.inRangeToAttack).filter(acceleratesDemise(attacker, _))),
        (true, matchups.view.filter(hasCombatPriority).filter(attacker.inRangeToAttack).filter(acceleratesDemise(attacker, _))),
        (true, assigned.view.filter(hasCombatPriority).filter(attacker.inRangeToAttack)),
        (true, matchups.view.filter(hasCombatPriority).filter(attacker.inRangeToAttack)),
        (true, closeDefense.view.filter(attacker.inRangeToAttack))),
      Seq.empty)
    val airStratum =
      if (Protoss.Dragoon(attacker) && attacker.totalHp >= dragoonAirPriorityMinTotalHp)
        Seq((true, dragoonAirBand(attacker, matchups)))
      else Seq.empty
    val strataUnfiltered = airStratum ++ strataUnfilteredInRange ++ Seq(
      (true, ?(engaged, assigned.view.filter(hasCombatPriority).filter(acceleratesDemise(attacker, _)), Seq.empty)),
      (true, ?(engaged, assigned.view.filter(hasCombatPriority),                                        Seq.empty)),
      (false, assigned),
      (true, ?(engaged, matchups.view.filter(hasCombatPriority).filter(acceleratesDemise(attacker, _)), Seq.empty)),
      (true, ?(engaged, matchups.view.filter(hasCombatPriority),                                        Seq.empty)),
      // Zealot static band (owner order 2026-12-31): statics
      // before the scored worker stratum, after intent/engaged.
      (true, ?(Protoss.Zealot(attacker), zealotStaticBand(attacker, matchups), Seq.empty)),
      (true, matchups))

    // Returns (rank by score?, targets)
    strataUnfiltered.view
      .map(p => (p._1, legalWithFilters(attacker, p._2, allFilters))).find(_._2.nonEmpty)
      .getOrElse((false, Seq.empty))
  }

  def best(attacker: FriendlyUnitInfo, filters: TargetFilter*): Option[UnitInfo] = {
    // Attackable pools only (AliveEnemyTargets); Commander.attack enforces the same registry.
    val assigned0     = attacker.targetsAssigned.getOrElse(Seq.empty).filter(t => AliveEnemyTargets.isValidTargetFor(attacker, t))
    val matchups0     = attacker.matchups.targets.filter(t => AliveEnemyTargets.isValidTargetFor(attacker, t))
    val assigned      = withoutBannedStatics(attacker, assigned0)
    val matchups      = withoutBannedStatics(attacker, matchups0)
    val engaged       = attacker.team.exists(_.engagedUpon)
    val allFilters    = (filtersRequired(attacker) ++ filters).toVector
    val closeDefense  = matchups.filter(t => pointBlankDefense(attacker.pixelDistanceEdge(t).toDouble, isPointBlankThreat(t.unitClass, attacker.flying)))
    val targetInRange = attacker.matchups.targetsInRange.exists(hasCombatPriority) || closeDefense.exists(attacker.inRangeToAttack)
    var output: Option[UnitInfo] = None
    // Dragoon air priority (owner order 2026-12-30): a healthy
    // dragoon (40+ total HP) designates an in-band air target
    // before every ground stratum - air units are the
    // dangerous, expensive kills. Runs ahead of targetInRange:
    // the +0.5-tile band can hold the only available target.
    if (Protoss.Dragoon(attacker) && attacker.totalHp >= dragoonAirPriorityMinTotalHp) {
      output = bestInStratum(attacker, dragoonAirBand(attacker, matchups), allFilters, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
      if (output.isDefined) return output
    }
    if (targetInRange) {
      // Point-blank defense first: prefiltered by class+distance
      // (Creep Colonies included), so no combat-priority term is needed.
      if (closeDefense.nonEmpty) {
        // Accelerates-demise required here too: a doomed building must not
        // steal volleys from undoomed combat; the accel=false point-blank
        // stratum after the combat strata still picks it before any worker.
        output = bestInStratum(attacker, closeDefense, allFilters, rankByScore = true, requireCombatPriority = false, requireInRange = true, requireAcceleratesDemise = true)
        if (output.isDefined) return output
      }

      output = bestInStratum(attacker, assigned, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = true,  requireAcceleratesDemise = true)
      if (output.isDefined) return output
      output = bestInStratum(attacker, matchups, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = true,  requireAcceleratesDemise = true)
      if (output.isDefined) return output
      output = bestInStratum(attacker, assigned, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = true,  requireAcceleratesDemise = false)
      if (output.isDefined) return output
      output = bestInStratum(attacker, matchups, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = true,  requireAcceleratesDemise = false)
      if (output.isDefined) return output
      // Doomed point-blank buildings (no combat priority - colonies!):
      // still before any worker below.
      if (closeDefense.nonEmpty) {
        output = bestInStratum(attacker, closeDefense, allFilters, rankByScore = true, requireCombatPriority = false, requireInRange = true, requireAcceleratesDemise = false)
        if (output.isDefined) return output
      }
    }
    if (engaged) {
      output = bestInStratum(attacker, assigned, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = false, requireAcceleratesDemise = true)
      if (output.isDefined) return output
      output = bestInStratum(attacker, assigned, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = false, requireAcceleratesDemise = false)
      if (output.isDefined) return output
    }
    output = bestInStratum(attacker, assigned, allFilters, rankByScore = false, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
    if (output.isDefined) return output
    if (engaged) {
      output = bestInStratum(attacker, matchups, allFilters, rankByScore = true, requireCombatPriority = true, requireInRange = false, requireAcceleratesDemise = true)
      if (output.isDefined) return output
      output = bestInStratum(attacker, matchups, allFilters, rankByScore = true, requireCombatPriority = true, requireInRange = false, requireAcceleratesDemise = false)
      if (output.isDefined) return output
    }
    // Zealot static band (owner order 2026-12-31): Sunken
    // Colony / Photon Cannon / Creep Colony (unfinished
    // included) outrank workers in zealot designation, after
    // intent and engaged-combat strata, before the scored
    // stratum workers fall to. A worker already in swing
    // range keeps its swing (band stands down; the in-range
    // strata above own it).
    if (Protoss.Zealot(attacker)) {
      output = bestInStratum(attacker, zealotStaticBand(attacker, matchups), allFilters, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
      if (output.isDefined) return output
    }
    // PvT Dark Templar focus (owner order 2027-01-01): a blade
    // with workers, tanks or a bunker inside four tiles
    // designates those ahead of ordinary buildings - the
    // brain's shelling gate reads the same kernel.
    if (Protoss.DarkTemplar(attacker)) {
      val foci = matchups.view.filter(t =>
        t.alive && (t.unitClass.isWorker || Terran.SiegeTankSieged(t) ||
          Terran.SiegeTankUnsieged(t) || Terran.Bunker(t))).toSeq
      val nearestFocusPx = foci.map(attacker.pixelDistanceEdge(_))
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      if (BeDarkTemplar.pvtFocusApplies(
          enemyIsTerran = matchups.exists(_.unitClass.isTerran),
          nearestFocusTiles = nearestFocusPx * Maff.inv32)) {
        output = bestInStratum(attacker, foci, allFilters, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
        if (output.isDefined) return output
      }
    }

    // Melee combat before workers (owner order 2027-01-01,
    // BetaStar f10698: zealots at the enemy base charged past
    // defenders at workers): with a warrior inside sight and
    // no worker already in weapon range, the warrior is the
    // designation - workers fall through to the scored stratum
    // below only when no warrior is near (or already in reach,
    // owned by the strata above). Assigned intent targets
    // above still win explicit squad orders.
    if (attacker.unitClass.melee) {
      val nearestWarriorPx = matchups.view
        .filter(t => t.alive && t.unitClass.isWarrior && ! t.unitClass.isBuilding)
        .map(attacker.pixelDistanceEdge(_)).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val workerInWeaponRange = attacker.matchups.targetsInRange.exists(t =>
        t.unitClass.isWorker && attacker.inRangeToAttack(t))
      if (meleeCombatBeforeWorkerApplies(
          isMelee = true,
          workerInWeaponRange = workerInWeaponRange,
          nearestWarriorEdgePx = nearestWarriorPx,
          sightPx = attacker.sightPixels.toDouble)) {
        output = bestInStratum(attacker, matchups.filter(t => t.unitClass.isWarrior && ! t.unitClass.isBuilding), allFilters, rankByScore = true, requireCombatPriority = true, requireInRange = false, requireAcceleratesDemise = false)
        if (output.isDefined) return output
      }
    }

    bestInStratum(attacker, matchups, allFilters, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
  }

  private def bestInStratum(
    attacker: FriendlyUnitInfo,
    targets: Iterable[UnitInfo],
    allFilters: IndexedSeq[TargetFilter],
    rankByScore: Boolean,
    requireCombatPriority: Boolean,
    requireInRange: Boolean,
    requireAcceleratesDemise: Boolean): Option[UnitInfo] = {
    var best        : UnitInfo = null
    var bestScore   : Double   = 0.0
    var found       : Boolean  = false
    val targetIterator = targets.iterator
    while (targetIterator.hasNext) {
      val target = targetIterator.next()
      val legal = ( ! requireCombatPriority || hasCombatPriority(target)) && ( ! requireInRange || attacker.inRangeToAttack(target)) && ( ! requireAcceleratesDemise || acceleratesDemise(attacker, target)) && legalByFilters(attacker, target, allFilters)
      if (legal) {
        if ( ! rankByScore) return Some(target)
        val score = attacker.targetScore(target)
        if ( ! found || score > bestScore) {
          found = true
          best = target
          bestScore = score
        }
      }
    }
    ?(found, Some(best), None)
  }

  private def legalByFilters(attacker: FriendlyUnitInfo, target: UnitInfo, allFilters: IndexedSeq[TargetFilter]): Boolean = {
    if (With.yolo.active) {
      attacker.canAttack(target) && TargetFilterType.legal(attacker, target)
    } else {
      var filterIndex = 0
      while (filterIndex < allFilters.length) {
        if ( ! allFilters(filterIndex).legal(attacker, target)) return false
        filterIndex += 1
      }
      true
    }
  }

  def best(attacker: FriendlyUnitInfo, whitelist: Iterable[UnitInfo]): Option[UnitInfo] = {
    best(attacker, TargetFilterWhitelist(whitelist))
  }

  def bestUnfiltered(attacker: FriendlyUnitInfo, targets: Iterable[UnitInfo]): Option[UnitInfo] = {
    Maff.maxBy(targets)(attacker.targetScore)
  }

  def legal(attacker: FriendlyUnitInfo, targets: Seq[UnitInfo], filters: TargetFilter*): Seq[UnitInfo] = {
    legalWithFilters(attacker, targets, filtersRequired(attacker) ++ filters)
  }

  private def legalWithFilters(attacker: FriendlyUnitInfo, targets: Seq[UnitInfo], allFilters: Seq[TargetFilter]): Seq[UnitInfo] = {
    // Override votes OR before the required chain ANDs (wall-in
    // port semantics): a TargetOverrideFilter legalizes a target
    // the required chain vetoes; required filters keep ANDing.
    val (overrides, required) = allFilters.partition(_.isInstanceOf[TargetOverrideFilter])
    targets.view.filter(target => ?(With.yolo.active,
      attacker.canAttack(target) && TargetFilterType.legal(attacker, target),
      required.forall(_.legal(attacker, target)) || overrides.exists(_.legal(attacker, target))))
  }

  def filtersRequired(attacker: FriendlyUnitInfo): Seq[TargetFilter] = {
    defaultFilters.view.filter(_.appliesTo(attacker))
  }

  def auditLegality(attacker: FriendlyUnitInfo, additionalFiltersRequired: TargetFilter*): Vector[(UnitInfo, Vector[(Boolean, TargetFilter)])] = {
    defaultTargets(attacker)._2
      .map(target => (
        target,
        (filtersRequired(attacker) ++ additionalFiltersRequired.filter(_.appliesTo(attacker)))
          .map(filter => (filter.legal(attacker, target), filter))
          .toVector
          .sortBy(_._1)
      ))
      .toVector
  }

  def auditScore(attacker: FriendlyUnitInfo): Vector[(UnitInfo, String, String, String)] = {
    defaultTargets(attacker)._2
      .map(target => (
        target,
        attacker.pixelDistanceEdge(target) * Maff.inv32,
        target.targetValue,
        attacker.targetScore(target)))
      .toVector
      .sortBy(-_._4)
      .map(s =>
        (s._1,
          s._2.toInt.toString,
          s._3.toInt.toString,
          s._4.toInt.toString))
  }
}
