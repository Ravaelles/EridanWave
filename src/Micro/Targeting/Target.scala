package Micro.Targeting

import Debugging.Probe
import Lifecycle.Enemy
import Lifecycle.With
import Mathematics.Maff
import Micro.Targeting.FiltersRequired.{TargetFilterAntiAir, TargetFilterCanAttack, TargetFilterCannonDiscipline, TargetFilterDragoonStaticFirst, TargetFilterEnemy, TargetFilterFocus, TargetFilterForceStatic, TargetFilterHallCleanup, TargetFilterMissing, TargetFilterOverlord, TargetFilterPointBlank, TargetFilterReaver, TargetFilterRush, TargetFilterScout, TargetFilterScourge, TargetFilterStayCloaked, TargetFilterType, TargetFilterVsTank, TargetFilterVulture, TargetFilterWallBust, TargetFilterWorkerDiscipline}
import Micro.Targeting.FiltersSituational.TargetFilterWhitelist
import ProxyBwapi.Orders
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.UnitFilters.IsWorker
import Utilities.?
import Micro.Actions.BehaviorContract

object Target extends BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)


  val defaultFilters: Vector[TargetFilter] = Vector(
    TargetFilterEnemy,
    TargetFilterCanAttack,
    TargetFilterMissing,
    TargetFilterType,
    TargetFilterScout,
    TargetFilterForceStatic,
    TargetFilterCannonDiscipline,
    TargetFilterDragoonStaticFirst,
    TargetFilterFocus,
    TargetFilterHallCleanup,
    TargetFilterPointBlank,
    TargetFilterStayCloaked,
    TargetFilterScourge,
    TargetFilterAntiAir,
    TargetFilterOverlord,
    TargetFilterReaver,
    TargetFilterRush,
    TargetFilterVulture,
    TargetFilterVsTank,
    TargetFilterWallBust,
    TargetFilterWorkerDiscipline)

  def choose(attacker: FriendlyUnitInfo, required: TargetFilter*): Option[UnitInfo] = {
    attacker.agent.toAttack = best(attacker, required: _*)
    attacker.agent.toAttack
  }

  private def hasCombatPriority(unit: UnitInfo): Boolean = {
    unit.unitClass.attacksOrCastsOrDetectsOrTransports
  }
  private def acceleratesDemise(attacker: UnitInfo, target: UnitInfo): Boolean = {
    DemiseGate.qualifies(
      target.unitClass.isStaticDefense,
      target.doomFrameAbsolute > With.frame + attacker.framesToConnectDamage(target) + 24)
  }

  def defaultTargets(attacker: FriendlyUnitInfo, filters: TargetFilter*): (Boolean, Seq[UnitInfo]) = {
    val assigned      = attacker.targetsAssigned.getOrElse(Seq.empty)
    val matchups      = attacker.matchups.targets
    val engaged       = attacker.team.exists(_.engagedUpon)
    val targetInRange = attacker.matchups.targetsInRange.exists(hasCombatPriority)
    val allFilters    = filtersRequired(attacker) ++ filters
    val strataUnfilteredInRange = ?(
      targetInRange,
      Seq(
        (true, assigned.view.filter(hasCombatPriority).filter(attacker.inRangeToAttack).filter(acceleratesDemise(attacker, _))),
        (true, matchups.view.filter(hasCombatPriority).filter(attacker.inRangeToAttack).filter(acceleratesDemise(attacker, _))),
        (true, assigned.view.filter(hasCombatPriority).filter(attacker.inRangeToAttack)),
        (true, matchups.view.filter(hasCombatPriority).filter(attacker.inRangeToAttack))),
      Seq.empty)
    val strataUnfiltered = strataUnfilteredInRange ++ Seq(
      (true, ?(engaged, assigned.view.filter(hasCombatPriority).filter(acceleratesDemise(attacker, _)), Seq.empty)),
      (true, ?(engaged, assigned.view.filter(hasCombatPriority),                                        Seq.empty)),
      (false, assigned),
      (true, ?(engaged, matchups.view.filter(hasCombatPriority).filter(acceleratesDemise(attacker, _)), Seq.empty)),
      (true, ?(engaged, matchups.view.filter(hasCombatPriority),                                        Seq.empty)),
      (true, matchups))

    // Returns (rank by score?, targets)
    strataUnfiltered.view
      .map(p => (p._1, legalWithFilters(attacker, p._2, allFilters))).find(_._2.nonEmpty)
      .getOrElse((false, Seq.empty))
  }

  def best(attacker: FriendlyUnitInfo, filters: TargetFilter*): Option[UnitInfo] = {
    // Target source (owner order): whoever names the victim signs it,
    // so the log shows exactly which class chose this target and the
    // split has nowhere to hide.
    def mark(source: String): Unit = attacker.agent.toAttackSource = source
    val assigned      = attacker.targetsAssigned.getOrElse(Seq.empty)
    val matchups      = attacker.matchups.targets
    val engaged       = attacker.team.exists(_.engagedUpon)
    val allFilters    = (filtersRequired(attacker) ++ filters).toVector
    val targetInRange = attacker.matchups.targetsInRange.exists(hasCombatPriority)
    var output: Option[UnitInfo] = None
    if (targetInRange) {
      // Suicide mission: inside the enemy base workers die first, combat
      // units second. In range, assigned before matchups, like the snipe
      // tiers below.
      if (attacker.isSuicideMission) {
        val suicidePick = firstInSources(attacker, assigned, matchups, allFilters, IsWorker, rankByScore = true, requireCombatPriority = false, requireInRange = true, requireAcceleratesDemise = false)
        if (suicidePick.isDefined) { mark("suicide"); return suicidePick }
        // Fight, not nearest (owner order, Beta base race): threats
        // outrank masonry - the assault spends itself on the army and
        // the defenses instead of chewing the nearest Gateway past a
        // firing Cannon while Dragoons answer for free. Order inside
        // the branch (owner order): workers in reach first (above),
        // then enemy combat units in reach, then defensive buildings
        // in reach, then the designation walk to combat units, then
        // to defenses - never a plain building while any of those
        // stands. Dark Templar keep their own doctrine below: a
        // suicide blade that cannot brawl must not march at a Cannon.
        if ( ! Protoss.DarkTemplar(attacker)) {
          def suicideWarrior(target: UnitInfo): Boolean =
            target.unitClass.isWarrior && ! IsWorker(target)
          def suicideStatic(target: UnitInfo): Boolean =
            target.unitClass.isStaticDefense
          val warriorPick = firstInSources(attacker, assigned, matchups, allFilters, suicideWarrior, rankByScore = true, requireCombatPriority = false, requireInRange = true, requireAcceleratesDemise = false)
          if (warriorPick.isDefined) { mark("suicide-threats"); return warriorPick }

          val staticPick = firstInSources(attacker, assigned, matchups, allFilters, suicideStatic, rankByScore = true, requireCombatPriority = false, requireInRange = true, requireAcceleratesDemise = false)
          if (staticPick.isDefined) { mark("suicide-threats"); return staticPick }

          val warriorFarPick = firstInSources(attacker, assigned, matchups, allFilters, suicideWarrior, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
          if (warriorFarPick.isDefined) { mark("suicide-threats"); return warriorFarPick }

          val staticFarPick = firstInSources(attacker, assigned, matchups, allFilters, suicideStatic, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
          if (staticFarPick.isDefined) { mark("suicide-threats"); return staticFarPick }
        }
      }

      output = focusedTarget(attacker, allFilters)
      if (output.isDefined) { mark("focused"); return output }

      output = meleeSharedTarget(attacker, allFilters)
      if (output.isDefined) { mark("melee"); return output }

      // Repairer snipe: a healthy unit tasked against a Terran building
      // kills the SCV currently repairing it first (unless the building
      // is nearly dead - then it finishes the building). Enforced even a
      // step out of normal range. The Focus filter is bypassed for this
      // pick on purpose; everything else still applies (no dueling
      // inside tank range).
      output = repairerSnipe(attacker, allFilters)
      if (output.isDefined) { mark("repairer"); return output }

      // Snipe priority: a visible Defiler, then Lurker, then Mutalisk in our
      // range outranks the generic duel pick, most wounded first inside each
      // tier. Assigned before matchups, and guaranteed-kill targets wait for
      // the reprise pass, like every other stratum on this ladder.
      def snipable(tier: Int)(target: UnitInfo): Boolean =
        ThreatPriority.snipable(target.visible, ThreatPriority.tier(Zerg.Defiler(target), Zerg.Lurker(target), Zerg.Mutalisk(target)), tier)
      // Guaranteed-kill targets wait for the reprise pass: demise-true
      // tiers first, then the same tiers again without the demise gate.
      val snipeTiers = Seq(ThreatPriority.defilerTier, ThreatPriority.lurkerTier, ThreatPriority.mutaliskTier)
      for (demise <- Seq(true, false); tier <- snipeTiers) {
        val sniped = firstInSources(attacker, assigned, matchups, allFilters, snipable(tier), rankByScore = true, requireCombatPriority = false, requireInRange = true, requireAcceleratesDemise = demise)
        if (sniped.isDefined) { mark("snipe"); return sniped }
      }

      output = bestInStratum(attacker, assigned, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = true,  requireAcceleratesDemise = true)
      if (output.isDefined) { mark("ladder-assigned-demise"); return output }

      output = bestInStratum(attacker, matchups, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = true,  requireAcceleratesDemise = true)
      if (output.isDefined) { mark("ladder-matchups-demise"); return output }

      output = bestInStratum(attacker, assigned, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = true,  requireAcceleratesDemise = false)
      if (output.isDefined) { mark("ladder-assigned"); return output }

      output = bestInStratum(attacker, matchups, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = true,  requireAcceleratesDemise = false)
      if (output.isDefined) { mark("ladder-matchups"); return output }
    }

    if (Protoss.DarkTemplar(attacker)) {
      // Dark Templar doctrine: whatever is hittable goes first, then sieged
      // tanks inside 6 tiles, then unsieged ones. Ranked by score inside each
      // stratum, assigned before matchups, like the rest of the ladder.
      def hittable(target: UnitInfo): Boolean =
        DarkTemplarTanks.hittable(attacker.tileDistanceEdge(target))
      def siegedNear(target: UnitInfo): Boolean =
        Terran.SiegeTankSieged(target) && DarkTemplarTanks.siegedNear(attacker.tileDistanceEdge(target))
      def unsiegedNear(target: UnitInfo): Boolean =
        Terran.SiegeTankUnsieged(target) && DarkTemplarTanks.unsiegedNear(attacker.tileDistanceEdge(target))

      for (doctrine <- Seq[UnitInfo => Boolean](hittable, siegedNear, unsiegedNear)) {
        val darkPick = firstInSources(attacker, assigned, matchups, allFilters, doctrine, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
        if (darkPick.isDefined) { mark("dark"); return darkPick }
      }
    }

    if (Protoss.Carrier(attacker) && CarrierTankHuntSeam.huntFor(attacker)) {
      // Carrier doctrine: a hunting wing always goes for the tanks in
      // range, sieged first. Ranked by score inside each stratum, assigned
      // before matchups, like the rest of the ladder.
      def siegedNear(target: UnitInfo): Boolean =
        Terran.SiegeTankSieged(target) && attacker.tileDistanceEdge(target) <= CarrierTankHunt.tankHuntTiles
      def unsiegedNear(target: UnitInfo): Boolean =
        Terran.SiegeTankUnsieged(target) && attacker.tileDistanceEdge(target) <= CarrierTankHunt.tankHuntTiles

      for (doctrine <- Seq[UnitInfo => Boolean](siegedNear, unsiegedNear)) {
        val carrierPick = firstInSources(attacker, assigned, matchups, allFilters, doctrine, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
        if (carrierPick.isDefined) { mark("carrier"); return carrierPick }
      }
    }

    if (engaged) {
      output = bestInStratum(attacker, assigned, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = false, requireAcceleratesDemise = true)
      if (output.isDefined) { mark("ladder-engaged-assigned-demise"); return output }

      output = bestInStratum(attacker, assigned, allFilters, rankByScore = true,  requireCombatPriority = true,  requireInRange = false, requireAcceleratesDemise = false)
      if (output.isDefined) { mark("ladder-engaged-assigned"); return output }
    }

    // Forced pack sync (owner order: concentrate on the designated
    // victim): a PvP dragoon healthy enough to trade walks its pack's
    // dragoon pick down instead of dueling whatever stands nearest -
    // scattered volleys donate the mirror. Only when the pick is
    // hittable or a short walk away, so the line converges instead of
    // chasing ghosts across the map. Doctrine picks above already spoke,
    // so this never overrules them.
    val forced = attacker.squad.flatMap(squad =>
      FocusMemory.read(squad).headOption.flatMap(id =>
        With.units.getId(id).filter(t =>
          Protoss.Dragoon(attacker) && attacker.totalHealth >= 45 &&
            t.isEnemy && Protoss.Dragoon(t) && attacker.canAttack(t, FocusFire.pvpBonusTiles) &&
            Enemy.protoss() && ! Enemy.terran() && ! Enemy.zerg)))
    if (forced.isDefined) { mark("forced"); return forced }

    // Incumbent stickiness across strata (owner order: finish what you
    // started): the ladder below re-picks every frame for order-less
    // fighters, so two near-equal targets trade the pick on movement
    // noise - every re-pick redirects the feet and the line splits its
    // damage instead of finishing one enemy. A live VISIBLE incumbent
    // the hull can still hit keeps the frame; a live visible incumbent
    // it cannot hit keeps it too while nothing hittable exists. Only a
    // hittable challenger over an unhittable incumbent re-picks, and
    // fogged memories never stick: sticking to a ghost the hull cannot
    // see parks it forever through the ghost hold below. Doctrine picks
    // above already spoke, so this never overrules them.
    val incumbent = attacker.agent.toAttack.filter(t =>
      t.alive && t.visible && attacker.canAttack(t) && t.likelyStillThere && legalByFilters(attacker, t, allFilters) &&
        (attacker.inRangeToAttack(t) || ! attacker.matchups.targetsInRange.exists(o => o.id != t.id && attacker.canAttack(o))))
    if (incumbent.isDefined) { mark("incumbent"); return incumbent }

    output = bestInStratum(attacker, assigned, allFilters, rankByScore = false, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
    if (output.isDefined) { mark("ladder-open"); return output }

    if (engaged) {
      output = bestInStratum(attacker, matchups, allFilters, rankByScore = true, requireCombatPriority = true, requireInRange = false, requireAcceleratesDemise = true)
      if (output.isDefined) { mark("ladder-engaged-matchups-demise"); return output }

      output = bestInStratum(attacker, matchups, allFilters, rankByScore = true, requireCombatPriority = true, requireInRange = false, requireAcceleratesDemise = false)
      if (output.isDefined) { mark("ladder-engaged-matchups"); return output }
    }

    // Remembered-base fallback: the live sources above are assigned
    // targets plus zone-scoped matchups, so a tracked base across a
    // choke is in neither and the line dresses instead of shooting.
    // AliveEnemies is the global registry (BeMutalisk already hunts
    // off it); the recall horizon keeps the fallback local - a fogged
    // contact never outranks a live one (releaseStaleTarget drops the
    // memory the moment anything hittable shows, and every live stratum
    // above already spoke), and past the horizon the march owns movement,
    // never the duel. Fogged non-buildings older than the memory
    // horizon never pick here either, or the release above drops a
    // ghost the ladder re-picks the same frame.
    val matchupsFresh = matchups.view.filter(t =>
      memoryFresh(t.unitClass.isBuilding, With.framesSince(t.lastSeen)))
    output = bestInStratum(attacker, matchupsFresh, allFilters, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
    if (output.isDefined) { mark("ladder-remembered"); return output }

    val tail = bestInStratum(attacker, rememberedNear(attacker), allFilters, rankByScore = true, requireCombatPriority = false, requireInRange = false, requireAcceleratesDemise = false)
    if (tail.isDefined) mark("ladder-recall")

    tail
  }

  /**
   * Tracked enemies the live sources miss, inside the recall horizon:
   * alive, non-chaff, believed-present, hittable, close. Same registry
   * BeMutalisk hunts off, minus the horizon the duel must not cross.
   * Fogged non-buildings older than the memory horizon never recall:
   * a ghost past it belongs to the release above, never to a walk.
   */
  private def rememberedNear(attacker: FriendlyUnitInfo): Seq[UnitInfo] =
    With.units.enemy.view.filter(e =>
      e.alive
      && ! TargetChaff.isChaff(e.unitClass)
      && e.likelyStillThere
      && attacker.canAttack(e)
      && Target.visibleHpLegal(Protoss.DarkTemplar(e), e.visible)
      && TargetRecall.shouldRecall(attacker.tileDistanceEdge(e))
      && memoryFresh(e.unitClass.isBuilding, With.framesSince(e.lastSeen))).toSeq

  // Assigned-before-matchups sweep for one predicate: the ladder's atom.
  // Every doctrine above walks the same two sources in the same order;
  // only the predicate and the flags change.
  private def firstInSources(
    attacker: FriendlyUnitInfo,
    assigned: Iterable[UnitInfo],
    matchups: Iterable[UnitInfo],
    allFilters: IndexedSeq[TargetFilter],
    predicate: UnitInfo => Boolean,
    rankByScore: Boolean,
    requireCombatPriority: Boolean,
    requireInRange: Boolean,
    requireAcceleratesDemise: Boolean): Option[UnitInfo] = {
    val inAssigned = bestInStratum(attacker, assigned.view.filter(predicate), allFilters, rankByScore, requireCombatPriority, requireInRange, requireAcceleratesDemise)
    if (inAssigned.isDefined) return inAssigned

    bestInStratum(attacker, matchups.view.filter(predicate), allFilters, rankByScore, requireCombatPriority, requireInRange, requireAcceleratesDemise)
  }

  private def bestInStratum(
    attacker: FriendlyUnitInfo,
    targets: Iterable[UnitInfo],
    allFilters: IndexedSeq[TargetFilter],
    rankByScore: Boolean,
    requireCombatPriority: Boolean,
    requireInRange: Boolean,
    requireAcceleratesDemise: Boolean): Option[UnitInfo] = {
    // Rows are the snapshot the kernel decides on: legality and score
    // read here at the seam, the pick itself lives in TargetPick, so the
    // same verdict answers in game and in a recorded-rows test.
    // The incumbent is the sticky anchor (last pick that WON), never
    // last frame's pick: a frame of illegality must not move it, or
    // the duel random-walks (see StickyAnchor).
    val anchorId = attacker.agent.stickyTarget
    val materialized = targets.toVector
    val rows = materialized.view.map(target => {
      val legal = ( ! requireCombatPriority || hasCombatPriority(target)) && ( ! requireInRange || attacker.inRangeToAttack(target)) && ( ! requireAcceleratesDemise || acceleratesDemise(attacker, target)) && legalByFilters(attacker, target, allFilters)
      TargetPick.Row(target.id, if (legal && rankByScore) attacker.targetScore(target) else 0.0, anchorId.contains(target.id), legal)
    })
    val pick = TargetPick.pick(rows, rankByScore).flatMap(id => materialized.find(_.id == id))
    pick.foreach { p =>
      val anchorAlive = anchorId.forall(id => Lifecycle.With.units.getId(id).exists(_.alive))
      val anchorLegal = rows.exists(row => anchorId.contains(row.id) && row.legal)
      attacker.agent.stickyTarget = StickyAnchor.next(anchorId, anchorAlive, anchorLegal, p.id)
      attacker.agent.stickyFrame = Lifecycle.With.frame
    }

    pick
  }

  // Mass fights fire as one: the squad's weakest reachable target outranks
  // each unit's own nearest pick, so damage concentrates instead of
  // spreading over the enemy line. Every hull takes the pack pick when
  // it can hit the victim at all - hulls out of reach walk it down
  // through the existing close-in instead of dueling their own nearest
  // (owner order: reach is per-hull and never unanimous, so gating on
  // it dissolves every pack into solo duels). Outside a mass fight
  // this is None and the ladder decides.
  private def focusedTarget(attacker: FriendlyUnitInfo, allFilters: IndexedSeq[TargetFilter]): Option[UnitInfo] = {
    val shared = FocusFire.sharedTarget(attacker)
    // Veto log (owner order): when the seam names a victim the ladder
    // refuses, the reason lands in the log - a filtered-out squad
    // victim is invisible fire-splitting, so the veto must justify
    // itself every time it fires.
    shared.foreach(t => {
      if ( ! attacker.canAttack(t)) Probe.note("TargetVeto", attacker.id, s"vetoed #${t.id} canAttack=false")
      else if ( ! legalByFilters(attacker, t, allFilters)) {
        val failed = filtersRequired(attacker).filter(_.appliesTo(attacker)).filterNot(_.legal(attacker, t))
        Probe.note("TargetVeto", attacker.id, s"vetoed #${t.id} filters=${failed.mkString(",")}")
      }
    })

    val sharedTaken = shared.filter(target => attacker.canAttack(target) && FocusFire.takesShared(
      attacker.inRangeToAttack(target)) && legalByFilters(attacker, target, allFilters))
    sharedTaken.orElse(
      // Designated but out of reach (owner order, 2Drag_v_3Zeal): never
      // walk it down into the guns - join whoever the pack already
      // shoots first, the most wounded in range only with nobody joined,
      // any enemy only past that. The feet keep whatever the duel owns.
      if (shared.exists(target => attacker.canAttack(target) && legalByFilters(attacker, target, allFilters)))
        mateJoinedInRange(attacker, allFilters).orElse(mostWoundedInRange(attacker, allFilters))
      else None)
  }

  /** Join-mates fallback (owner order, 2Drag_v_3Zeal): whoever the pack
    * already shoots, most wounded of those - one sequence instead of
    * every hull wound-ranking alone. */
  private def mateJoinedInRange(attacker: FriendlyUnitInfo, allFilters: IndexedSeq[TargetFilter]): Option[UnitInfo] = {
    val hittable = hittableWounds(attacker, allFilters)
    val mateIds = attacker.squad.toSeq.flatMap(_.attackers).filter(_.id != attacker.id)
      .flatMap(_.friendly.flatMap(_.agent.toAttack.map(_.id))).toSet
    val joined = FocusFire.joinMates(hittable.map(h => (h._1, h._2)).toMap, mateIds)
    // Join log (owner order): the fallback names its victim, so the next
    // batch reads joins off the log instead of re-deriving them - a silent
    // convergence is invisible fire-concentration.
    joined.foreach(id => Probe.note("FocusJoin", attacker.id, s"joined #$id"))
    joined.flatMap(id => hittable.find(_._1 == id).map(_._3))
  }
  /** Most wounded hittable victim (owner order, 2Drag_v_3Zeal): raw
    * missing HP in range now - the out-of-range designated pick never
    * walks the hull down, this pick does the shooting instead. */
  private def mostWoundedInRange(attacker: FriendlyUnitInfo, allFilters: IndexedSeq[TargetFilter]): Option[UnitInfo] = {
    val hittable = hittableWounds(attacker, allFilters)
    MostWounded.pick(hittable.map(_._1), hittable.map(_._1).toSet, id => hittable.find(_._1 == id).map(_._2).getOrElse(0))
      .flatMap(id => hittable.find(_._1 == id).map(_._3))
  }

  /** Hittable victims with their wounds, one home for both fallbacks above. */
  private def hittableWounds(attacker: FriendlyUnitInfo, allFilters: IndexedSeq[TargetFilter]): Vector[(Int, Int, UnitInfo)] =
    attacker.matchups.targets.view
      .filter(t => t.alive && attacker.canAttack(t) && attacker.inRangeToAttack(t) && legalByFilters(attacker, t, allFilters))
      .map(t => (t.id, t.unitClass.maxHitPoints + t.unitClass.maxShields - t.totalHealth, t)).toVector

  // Melee shared chew: the pack's weakest reachable target outranks each
  // blade's own pick, so damage concentrates instead of spreading over
  // the enemy pack. Blades that can hit the victim take the chew and
  // close through the charge; out-of-reach blades converge on it
  // instead of dueling alone (same owner order as the ranged focus:
  // reach is per-hull and never unanimous). The kernel owns the who,
  // the ladder owns the legality.
  private def meleeSharedTarget(attacker: FriendlyUnitInfo, allFilters: IndexedSeq[TargetFilter]): Option[UnitInfo] =
    MeleeFocus
      .sharedTarget(attacker)
      .filter(target => attacker.canAttack(target) && legalByFilters(attacker, target, allFilters))

  private def repairerSnipe(attacker: FriendlyUnitInfo, allFilters: IndexedSeq[TargetFilter]): Option[UnitInfo] = {
    if (attacker.totalHealth < RepairerSnipe.healthyHp) return None

    val buildings = (attacker.agent.toAttack.toSeq ++ attacker.targetsAssigned.getOrElse(Seq.empty))
      .filter(b => b.unitClass.isBuilding && b.player.isTerran && b.alive && RepairerSnipe.shouldSnipe(attacker.totalHealth, b.totalHealth))
    if (buildings.isEmpty) return None

    val repairing = buildings.toSet
    Maff.minBy(attacker.matchups.targets.view.filter(t =>
      Terran.SCV(t)
      && t.visible
      && t.order == Orders.Repair
      && t.orderTarget.exists(repairing.contains)
      && attacker.canAttack(t)
      && RepairerSnipe.inChaseRange(
        attacker.tileDistanceEdge(t),
        attacker.pixelRangeAgainst(t) * Maff.inv32)))(
      attacker.pixelDistanceEdge)
      .filter(t => legalByFilters(attacker, t, allFilters.filterNot(_.isInstanceOf[TargetOverrideFilter])))
  }

  // Confirmed corpses are never legal: remembered units keep alive=true,
  // so this only drops Visibility.Dead, in every stratum at once.
  // Override votes OR, required votes AND: the old focus OR-chain now
  // lives in four objects, but a target still needs one override vote
  // plus every required vote - splitting the chain must not invert it.
  private def votesLegal(attacker: FriendlyUnitInfo, target: UnitInfo, allFilters: Seq[TargetFilter]): Boolean = {
    val (overrides, required) = allFilters.partition(_.isInstanceOf[TargetOverrideFilter])

    (overrides.isEmpty || overrides.exists(_.legal(attacker, target))) && required.forall(_.legal(attacker, target))
  }

  private def legalByFilters(attacker: FriendlyUnitInfo, target: UnitInfo, allFilters: IndexedSeq[TargetFilter]): Boolean = {
    if ( ! target.alive) return false

    if (With.yolo.active) return attacker.canAttack(target) && TargetFilterType.legal(attacker, target)

    votesLegal(attacker, target, allFilters)
  }

  def best(attacker: FriendlyUnitInfo, whitelist: Iterable[UnitInfo]): Option[UnitInfo] = {
    best(attacker, TargetFilterWhitelist(whitelist))
  }

  /**
   * Memory release (pure booleans for the suite): a fogged contact never
   * outranks a live one. With another hittable target in range the ladder
   * must re-pick instead of posing at a memory - the caller feeds live
   * visibility; this only combines the flags.
   */
  def shouldDropMemory(targetVisible: Boolean, otherHittableInRange: Boolean): Boolean =
    ! targetVisible && otherHittableInRange

  /** Fogged-memory horizon, in frames (owner order): a non-building
    * recollection never re-verified past this drops even with nothing
    * else hittable - parking on a ghost until timeout donates the game.
    * Masonry never expires: buildings do not move, so a remembered gun
    * is still a gun. Re-verification (a fresh sighting) restarts the
    * clock through lastSeen. */
  val memoryHorizonFrames: Int = 360

  /** Too old to duel (pure frames for the suite): past the horizon a
    * fogged non-building memory is a ghost, not a contact. */
  def memoryExpired(isBuilding: Boolean, framesSinceSeen: Int): Boolean =
    ! memoryFresh(isBuilding, framesSinceSeen)

  /** Fresh enough to duel or recall (pure frames for the suite): masonry
    * never expires, live sightings are always fresh - only fogged
    * non-buildings age out past the horizon. */
  def memoryFresh(isBuilding: Boolean, framesSinceSeen: Int): Boolean =
    isBuilding || framesSinceSeen <= memoryHorizonFrames

  /**
   * Duel-worthy target (pure booleans for the suite): a warrior holds
   * its march only for a target it could hit with detection on.
   * Zealots froze under an Overlord contact while the march held the
   * duel and the maneuvers tugged home and out every few frames - a
   * harmless spectator never pins the line. Non-warriors keep their
   * targets (casters aim through toAttack), goons keep their Templar
   * hunt and dragoons their pest control.
   */
  def holdsDuelTarget(isWarrior: Boolean, canHitEvenDetected: Boolean): Boolean =
    ! isWarrior || canHitEvenDetected

  /**
   * Visible-HP gate (pure booleans for the suite): a fogged Dark Templar
   * memory carries stale hit points the duel must never pick - without
   * eyes on the blade there is nothing to shoot, only a walk into two
   * free swipes. Other recalls keep the old horizon rule untouched.
   */
  def visibleHpLegal(isDarkTemplar: Boolean, targetVisible: Boolean): Boolean =
    ! isDarkTemplar || targetVisible

  /**
   * Liftoff release (pure booleans for the suite): a grounded target that
   * takes to the air is gone for whoever cannot hit air. Reavers and
   * Zealots holding a tasked building through its liftoff would chew thin
   * air instead of re-picking, so the slot releases the moment the
   * building flies and the ladder picks something hittable.
   */
  def shouldDropLifted(isFlyingBuilding: Boolean, canHitAir: Boolean): Boolean =
    isFlyingBuilding && ! canHitAir


  def legal(attacker: FriendlyUnitInfo, targets: Seq[UnitInfo], filters: TargetFilter*): Seq[UnitInfo] = {
    legalWithFilters(attacker, targets, filtersRequired(attacker) ++ filters)
  }

  private def legalWithFilters(attacker: FriendlyUnitInfo, targets: Seq[UnitInfo], allFilters: Seq[TargetFilter]): Seq[UnitInfo] = {
    targets.view.filter(target => target.alive && ?(With.yolo.active,
      attacker.canAttack(target) && TargetFilterType.legal(attacker, target),
      votesLegal(attacker, target, allFilters)))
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

