package Tactic

import Information.Counting.MacroCounter
import Information.Geography.Types.Base
import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Micro.Targeting.CarrierBrawl
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Defense.{DefenseDivision, GetDefenseBase}
import Tactic.Squads._
import Tactic.Squads.Decisions.OurBaseUnderAttack
import Tactic.Squads.Decisions.RetreatHome
import Tactic.Squads.attack.DarkTemplarSplit
import Tactic.Squads.defense.BaseGuardPost
import Tactic.Squads.defense.SquadBaseGuards
import Tactic.Squads.defense.SquadDefendBase
import Tactic.Squads.attack.SquadAttack
import Tactic.Squads.attack.SquadBackstabProxy
import Tactic.Squads.attack.SquadRazeExpansion
import Tactic.Squads.Qualities.Qualities
import Utilities.?
import Utilities.Time.Minutes
import Utilities.UnitCounters.CountUpTo
import Utilities.UnitFilters._
import Utilities.UnitPreferences.PreferClose

import scala.collection.mutable.{ArrayBuffer, ListBuffer}

/**
 * Squad staffing (owner order: one home for the draft): every frame the
 * freelancers flow to defense squads, base guards, the attack squad and
 * the raze detail in priority order, then the trace boards publish.
 * Split from Tactician, which keeps the wiring and the onRun sequence -
 * the draft reads the squads Tactician owns, never the other way round.
 */
final class SquadStaffing(tactician: Tactician) {

  private val defenseReasons = new ListBuffer[String]

  def reasons: Seq[String] = defenseReasons.toSeq
  private def enemyCensus(enemies: Iterable[UnitInfo]): String =
    enemies.toSeq.groupBy(_.unitClass.toString).toSeq.sortBy(-_._2.size).map { case (c, us) => f"$c(${us.size})" }.mkString(" ")
  private def armyWarriors: Int = With.units.ours.count(_.unitClass.isWarrior)

  /**
   * Small deathball holds every hull (thin game seam over the suite
   * kernel): ladder PvP/PvZ below twenty warriors staffs no
   * base-assigned squads and recalls the ones it holds - every warrior
   * marches with Alpha instead of feeding piecemeal. UMS keeps today's
   * draft (baseless maps staff no home squads anyway).
   */
  private def smallDeathball: Boolean =
    ! RetreatHome.baselessMap &&
      (With.enemies.exists(_.isProtoss) || With.enemies.exists(_.isZerg)) &&
      ClusterSplit.keepTogether(armyWarriors)

  // Small deathball recalls its guards (owner order, PvP/PvZ): every
  // base-assigned warrior rejoins Alpha instead of holding a division
  // or a post the draft below skips - the threatened base pulls the
  // whole squad home through the attack vote instead of detaching it.
  private def recallBaseDefenders(): Unit = {
    (tactician.defenseSquads.values.toVector :+ tactician.baseGuards)
      .flatMap(_.units).filter(_.unitClass.isWarrior).foreach(u => {
        tactician.attackSquad.addUnit(u)
        With.recruiter.lockTo(tactician.attackSquad.lock, u)
      })
  }
  private def noteDefenseStaffed(reason: String, units: Int, enemies: String): Unit = {
    if (units > 0) defenseReasons += f"$reason:${units}war $enemies [army $armyWarriors]"
  }
  def run(): Unit = {
    defenseReasons.clear()
    forceDarkTemplarAttack()
    val squadsDefending = defendDivisions()

    // Proactive DT defense
    tactician.catchDTs.launch()

    // Get freelancers
    val freelancers = (new ListBuffer[FriendlyUnitInfo] ++ With.recruiter.available.view.filter(u => IsRecruitableForCombat(u) && ! Zerg.Overlord(u)))
      .sortBy(u => (u.unitClass.isTransport, - u.frameDiscovered)) // New units first, with transports after other candidates so squads that need them can still claim them
    val freelancerCountInitial  = freelancers.size

    // Small deathball holds every hull (owner order, PvP/PvZ): below
    // twenty warriors the draft skips base-assigned squads outright and
    // recalls the ones it holds - the first freelancer draft below would
    // otherwise split a 9-unit army across the base and Alpha. Terran
    // and bigger armies keep today's draft and trim.
    if ( ! smallDeathball) {
      fillDefenseSquads(squadsDefending, freelancers)
      defendVsMutas(freelancers)
      defendVsDrops(freelancers, freelancerCountInitial)
      defendVsBreach(freelancers)
      staffBaseGuards(freelancers)
    } else {
      recallBaseDefenders()
    }
    // A threatened base with a small army owns every warrior: the cluster
    // consolidates home instead of trimming defenders back out, so the
    // split-trim below stays out of the way while consolidation runs.
    val smallHold = squadsDefending.nonEmpty &&
      ClusterSplit.keepTogether(With.units.ours.count(_.unitClass.isWarrior))
    if ( ! smallHold) enforceClusterSplit()
    fillAttackSquad(freelancers, squadsDefending)
    staffRazeSquad()
    attachLoneDarkTemplar()
    pullDefenseWorkers(squadsDefending)
    attachSCVs()
    TacticianBoards.publishSquads(tactician, reasons)
    TacticianBoards.publishEnemy()
  }

  // Squad census for the trace: Alpha and Beta attack squads plus every
  // staffed home base, numbered oldest-first by town hall id. Empty
  // squads stay out so the rows only appear while they mean something.
  private def defendDivisions(): Seq[(DefenseDivision, SquadDefendBase)] = {
    /////////////
    // DEFENSE //
    /////////////

    val defenseDivisions = With.battles.divisions
      .filter(d => d.bases.exists(b => (b.isOurs || b.plannedExpoRecently) && ! b.isEnemy))
      .map(new DefenseDivision(_))
      .filter(_.needsDefense)
      .sortBy(_.attackKeyDistanceTo((With.geography.home.center)))

    val squadsDefending = defenseDivisions.map(d => (d, tactician.defenseSquads(d.base))).distinct

    // Assign division to each squad
    squadsDefending.foreach(p => {
      p._2.setEnemies(p._1.enemiesOuter)
      p._2.vicinity = p._1.attackCentroidKey
    })
    squadsDefending
  }
  /**
   * Unseen-blade window (ForceGlobalAttack seam): with our first Dark
   * Templar alive in a Protoss or Terran macro game and no mobile
   * detection on the enemy, the fire support decides the game now - set
   * the global attack whatever the score says instead of sitting home.
   * Latches like every attack decision: gameplans that re-decide every
   * frame keep their own say.
   */
  private def forceDarkTemplarAttack(): Unit = {
    if (ForceGlobalAttack.shouldForce(
      enemyIsProtoss     = With.enemies.exists(_.isProtoss),
      enemyIsTerran      = With.enemies.exists(_.isTerran),
      haveDarkTemplar    = MacroFacts.have(Protoss.DarkTemplar),
      enemyHasDetection  = With.units.enemy.exists(e => e.alive && e.isAny(Protoss.Observer, Terran.ScienceVessel)),
      macroGame          = ! RetreatHome.baselessMap)) {
      With.blackboard.wantToAttack.set(true)
    }
  }
  private def fillDefenseSquads(squadsDefending: Seq[(DefenseDivision, SquadDefendBase)], freelancers: ListBuffer[FriendlyUnitInfo]): Unit = {
    val before = freelancers.size
    // First satisfy each defense squad
    // First pass gets essential defenders
    // Second pass gets additional defenders to be sure
    Seq(1.0, 0.75).foreach(ratio => squadsDefending.foreach(squad => Assignment.squadsPick(freelancers, Seq(squad._2), ratio)))
    // PvP deathball (owner order): below twenty-five warriors every base
    // squad holds at most one hull - detachments split a small ball into
    // free kills, so everything past the first guard marches with Alpha
    // instead. The min-detachment top-up below stays off.
    if (ClusterSplit.keepSingles(With.enemies.exists(_.isProtoss), With.units.ours.count(_.unitClass.isWarrior))) {
      squadsDefending.foreach { case (_, squad) =>
        squad.unitsNext.view.filter(_.unitClass.isWarrior).drop(1).toVector.foreach(extra => {
          tactician.attackSquad.addUnit(extra)
          With.recruiter.lockTo(tactician.attackSquad.lock, extra)
        })
      }
    } else {
      // Detachments answer real attacks at fighting strength, never piecemeal.
      squadsDefending.foreach { case (_, squad) =>
        Assignment.unitsPick(
          freelancers,
          Seq(squad),
          filter = (f, s) => f.unitClass.isWarrior && s.unitsNext.count(_.unitClass.isWarrior) < ClusterSplit.minDetachment)
      }
    }
    noteDefenseStaffed("division", before - freelancers.size, enemyCensus(squadsDefending.flatMap(_._2.enemies).distinct))
  }
  private def defendVsMutas(freelancers: ListBuffer[FriendlyUnitInfo]): Unit = {
    // Proactive Muta defense with Archon
    if (With.scouting.enemyProximity < 0.5 && MacroFacts.enemyHasShown(Zerg.Mutalisk) && ( ! With.blackboard.wantToAttack() || ! tactician.acePilots.hasFleet)) {
      val before = freelancers.size
      Assignment.unitsPick(
        freelancers,
        With.geography.ourBases.filter(MacroFacts.isMiningBase).map(tactician.defenseSquads(_)),
        filter = (f, s) => Protoss.Archon(f) && s.unitsNext.isEmpty)
      noteDefenseStaffed("mutas", before - freelancers.size, f"Mutalisk(${MacroFacts.enemiesShown(Zerg.Mutalisk)})")
    }
  }
  private def defendVsDrops(freelancers: ListBuffer[FriendlyUnitInfo], freelancerCountInitial: Int): Unit = {
    // Proactive drop/harassment defense
    if (With.scouting.enemyProximity < 0.5 && (
      (With.geography.ourBases.map(_.metro).distinct.size > 1 && With.frame > Minutes(10)())
      || With.unitsShown.any(Terran.Vulture, Terran.Dropship))) {

      val defenseDivisions = With.battles.divisions
        .filter(d => d.bases.exists(b => (b.isOurs || b.plannedExpoRecently) && ! b.isEnemy))
        .map(new DefenseDivision(_))
        .filter(_.needsDefense)
      val dropVulnerableBases = With.geography.ourBases.filter(b =>
        b.workerCount >= 3
        && ! defenseDivisions.exists(_.division.bases.contains(b)) // If it was in a defense division, it should have received some defenders already
        && b.metro.bases.view.flatMap(_.ourUnits).count(_.isAny(IsAll(IsComplete, IsAny(Terran.Factory, Terran.Barracks, Protoss.Gateway, IsHatchlike, Protoss.PhotonCannon, Terran.Bunker, Zerg.SunkenColony)))) < 3)

      val qualifiedClasses =
        ?(With.enemies.exists(_.isTerran),
        Seq(Terran.Marine, Terran.Vulture, Terran.Goliath, Protoss.Dragoon, Protoss.Archon, Zerg.Hydralisk, Zerg.Lurker),
        Seq(Terran.Marine, Terran.Firebat, Terran.Vulture, Terran.Goliath, Protoss.Zealot, Protoss.Dragoon, Protoss.Archon, Zerg.Zergling, Zerg.Hydralisk, Zerg.Lurker))

      val before = freelancers.size
      Assignment.unitsPick(
        freelancers,
        dropVulnerableBases.map(tactician.defenseSquads(_)),
        filter = (f, s) => qualifiedClasses.exists(_(f)) && s.unitsNext.size < Math.min(3, freelancerCountInitial / 12))
      noteDefenseStaffed("drops", before - freelancers.size,
        f"Vulture(${MacroFacts.enemiesShown(Terran.Vulture)}) Dropship(${MacroFacts.enemiesShown(Terran.Dropship)})")
    }
  }

  // Standing guard: from twenty warriors the army spares bodies for home
  // (air-and-ground hitters first), posted at the natural choke, answering
  // enemies at any base. Sized through the lock counter, so ablation shrinks
  // it when the army bleeds and zeroes it below twenty warriors.
  // Carriers answer home breaches: two or more ground enemies in our main
  // or natural pull a full wing (ten-plus interceptors) off the line to the
  // breached base. Single raiders are left to static defense and workers.
  private def defendVsBreach(freelancers: ListBuffer[FriendlyUnitInfo]): Unit = {
    // No lone carrier answer below twenty warriors: a real breach raises
    // defense divisions and the consolidation brings the whole cluster -
    // carriers alone would split exactly what must stay whole.
    if (ClusterSplit.keepTogether(With.units.ours.count(_.unitClass.isWarrior))) return

    val carriers = freelancers.filter(Protoss.Carrier).toVector
    if (carriers.isEmpty) return
    if (carriers.view.flatMap(_.interceptors).count(_.complete) < CarrierBrawl.minInterceptors) return

    // UMS maps have no bases: nothing to defend, and ourMain has no heart.
    if (With.geography.ourBases.isEmpty) return

    val homes = With.geography.ourMain +: With.geography.ourMain.natural.toSeq
    val groundFoes = With.units.enemy.view.filterNot(_.flying).map(_.pixel).toVector
    val breached = homes.filter(h => OurBaseUnderAttack.atLeastTwoGroundEnemies(h.heart.center, groundFoes))
    if (breached.isEmpty) return

    With.logger.debug(f"Carriers answering breach: ${carriers.size} to ${breached.size} base(s)")
    val before = freelancers.size
    var intruders = 0
    carriers.foreach(c => {
      val home = Maff.minBy(breached)(_.heart.center.pixelDistanceSquared(c.pixel)).getOrElse(breached.head)
      val raiders = With.units.enemy.filter(e => ! e.flying && home.heart.center.tile.tileDistanceFast(e.tile) <= OurBaseUnderAttack.breachRadiusTiles)
      intruders += raiders.size
      c.squadIntend(this).setTerminus(home.heart.center).setTargets(raiders)
      freelancers -= c
    })
    noteDefenseStaffed("breach", before - freelancers.size, f"ground($intruders)")
  }
  private def staffBaseGuards(freelancers: ListBuffer[FriendlyUnitInfo]): Unit = {
    val wanted = BaseGuardStaffing.guardsFor(With.units.ours.count(_.unitClass.isWarrior))
    tactician.baseGuards.lock.setCounter(CountUpTo(wanted))
    if (wanted > 0) {
      tactician.baseGuards.vicinity = BaseGuardPost()
      val before = freelancers.size
      Assignment.unitsPick(
        freelancers,
        Seq(tactician.baseGuards),
        filter = (f, s) => Protoss.Dragoon(f) && s.unitsNext.size < wanted)
      Assignment.unitsPick(
        freelancers,
        Seq(tactician.baseGuards),
        filter = (f, s) => Protoss.Zealot(f) && s.unitsNext.size < wanted)
      noteDefenseStaffed("guards", before - freelancers.size, "standing")
    }
  }

  // Cluster split: most of the army always stays main, or contains break
  // the moment home needs bodies. Trims defense squads (never their last
  // guard, never missions) back under forty-five percent delegated.
  private def enforceClusterSplit(): Unit = {
    val totalWarriors = With.units.ours.count(_.unitClass.isWarrior)
    val inAttack = tactician.attackSquad.units.count(_.unitClass.isWarrior)
    var delegated = totalWarriors - inAttack
    if ( ! ClusterSplit.overDelegated(totalWarriors, delegated)) return

    var trimmed = true
    while (trimmed && ClusterSplit.overDelegated(totalWarriors, delegated)) {
      trimmed = false
      val guardFloor = Math.min(1, BaseGuardStaffing.guardsFor(totalWarriors))
      val donors = tactician.defenseSquads.values.toVector.filter(_.unitsNext.size > 1) ++
        Vector(tactician.baseGuards).filter(_.unitsNext.size > guardFloor)
      val donor = donors
        .sortBy(-_.unitsNext.size).headOption
        .flatMap(squad => Maff.minBy(squad.unitsNext.filter(_.unitClass.isWarrior))(squad.candidateValue).map((squad, _)))
      donor.foreach { case (squad, victim) =>
        tactician.attackSquad.addUnit(victim)
        With.recruiter.lockTo(tactician.attackSquad.lock, victim)
        delegated -= 1
        trimmed = true
      }
    }
  }

  // Lone Templar escort: the only Dark Templar a regular squad may ever
  // hold. A grown army shelters exactly one; the raiders keep the rest,
  // and small armies leave every blade raiding, so none sits squadless.
  private def attachLoneDarkTemplar(): Unit = {
    if (tactician.attackSquad.units.exists(_.isAny(Protoss.DarkTemplar))) return

    val armyWarriors = With.units.ours.count(_.unitClass.isWarrior)
    if (armyWarriors < DarkTemplarSplit.armyForEscort) return

    Maff.minBy(With.recruiter.available.filter(_.isAny(Protoss.DarkTemplar)))(_.frameDiscovered)
      .foreach(dt => {
        tactician.attackSquad.addUnit(dt)
        With.recruiter.lockTo(tactician.attackSquad.lock, dt)
      })
  }
  private def fillAttackSquad(freelancers: ListBuffer[FriendlyUnitInfo], squadsDefending: Seq[(DefenseDivision, SquadDefendBase)]): Unit = {
    val smallArmy = ClusterSplit.keepTogether(With.units.ours.count(_.unitClass.isWarrior))
    if (smallArmy && squadsDefending.nonEmpty && ! smallDeathball) {
      consolidateSmallArmy(squadsDefending, freelancers)

      return
    }

    if (smallArmy) recallSplinters()
    if (shouldStaffAttackSquad(freelancers) || smallDeathball) {
      primeAttackSquadQualities()
      Assignment.unitsPick(freelancers, Seq(tactician.attackSquad))
    } else if (With.geography.ourBases.nonEmpty) {
      // No own bases on UMS maps: nothing to defend, so freelancers keep the
      // terminus UmsMode gave them instead of joining phantom defense squads.
      Assignment.unitsPick(freelancers, defenseSquadsFor(squadsDefending))
    }
  }

  // Small army never splits: details raised earlier walk home while the
  // cluster is still whole, so no two-unit raid dies abroad alone. Runs
  // only with nobody to defend; a threatened base absorbs the splinters
  // directly through consolidation instead.
  private def recallSplinters(): Unit = {
    (tactician.razeSquad.units ++ tactician.backstabProxy.units).toVector.foreach(u => {
      tactician.attackSquad.addUnit(u)
      With.recruiter.lockTo(tactician.attackSquad.lock, u)
    })
  }

  // Small army under attack defends as one: every warrior - the main
  // cluster, the raze detail, the backstab - joins the most threatened
  // base, and every freelancer follows. Nothing stays out to die free.
  private def consolidateSmallArmy(squadsDefending: Seq[(DefenseDivision, SquadDefendBase)], freelancers: ListBuffer[FriendlyUnitInfo]): Unit = {
    val home = squadsDefending.head._2
    (tactician.attackSquad.units ++ tactician.razeSquad.units ++ tactician.backstabProxy.units).toVector.foreach(u => {
      home.addUnit(u)
      With.recruiter.lockTo(home.lock, u)
    })
    Assignment.unitsPick(freelancers, defenseSquadsFor(squadsDefending))
  }

  // Raze split: while the main army contains, a live enemy expansion pays
  // for their whole war - peel ten warriors off the attack squad to raze
  // it. The detail walks home on its own once the town hall falls, so the
  // contain never bleeds out through an open tab.
  private def staffRazeSquad(): Unit = {
    // No detail below twenty warriors even at a real expansion: the raid
    // would meet a defended base with a handful, and a threatened home
    // needs those bodies worse. The merge below walks any raised detail
    // back into the main army instead of leaving it abroad.
    if (SquadRazeExpansion.expansionTarget.isEmpty ||
      ClusterSplit.keepTogether(With.units.ours.count(_.unitClass.isWarrior))) {
      tactician.razeSquad.units.foreach(u => {
        tactician.attackSquad.addUnit(u)
        With.recruiter.lockTo(tactician.attackSquad.lock, u)
      })

      return
    }

    val mine = tactician.razeSquad.units.count(_.unitClass.isWarrior)
    val attackWarriors = tactician.attackSquad.units.count(_.unitClass.isWarrior)
    // Weak-army raid: too weak to contain, still raze - a few warriors
    // detach for the detected expansion while the army keeps its reserve.
    val need = ?(ContainStatus.now(),
      SquadRazeExpansion.donorsNeeded(mine, attackWarriors),
      SquadRazeExpansion.donorsNeededWeak(mine, attackWarriors))
    val donors = tactician.attackSquad.units.view
      .filter(_.unitClass.isWarrior)
      .sortBy(tactician.attackSquad.candidateValue)
    donors.take(need).foreach(donor => {
      tactician.razeSquad.addUnit(donor)
      With.recruiter.lockTo(tactician.razeSquad.lock, donor)
    })
  }
  /**
   * If we want to attack and enough freelancers remain, populate the attack
   * squad. On UMS maps there are no bases to defend and no macro call to
   * attack, so the squad would starve: units stay squadless with UmsMode
   * termini and nobody (HuntContact, detectors, formations) owns them. Staff
   * it anyway.
   */
  private def shouldStaffAttackSquad(freelancers: ListBuffer[FriendlyUnitInfo]): Boolean = {
    // The previous guard compared the freelancer value against itself, so
    // it never vetoed anything. The initial value it meant to compare
    // against was read before defense assignment and never kept; staff on
    // squadIntent alone until "enough remain" has a real measure.
    (With.blackboard.wantToAttack() || RetreatHome.baselessMap) && (With.blackboard.yoloing() || freelancers.nonEmpty)
  }
  /** Let's set the attack squad up for success against what the enemy has shown. */
  private def primeAttackSquadQualities(): Unit = {
    val attackQualities = tactician.attackSquad.qualityCounter.qualitiesEnemy
    if (MacroFacts.enemyHasShown(Terran.MachineShop, Terran.Vulture, Terran.SpiderMine, Terran.SiegeTankUnsieged, Terran.SiegeTankSieged)) {
      attackQualities.increaseTo(Qualities.Vulture,     (Terran.Vulture.subjectiveValue * Math.max(3, With.units.countEnemy(Terran.Vulture))).toInt)
      attackQualities.increaseTo(Qualities.SpiderMine,  3 * Terran.SpiderMine.subjectiveValue.toInt)
      attackQualities.increaseTo(Qualities.Cloaked,     3 * Terran.SpiderMine.subjectiveValue.toInt)
    }
    if (MacroFacts.enemyDarkTemplarLikely) {
      attackQualities.increaseTo(Qualities.Cloaked, Protoss.DarkTemplar.subjectiveValue.toInt)
    }
    if (MacroFacts.enemyLurkersLikely) {
      attackQualities.increaseTo(Qualities.Cloaked, Zerg.Lurker.subjectiveValue.toInt)
    }
  }
  /** Active defense squads, or one raised at the base worth holding most. */
  private def defenseSquadsFor(squadsDefending: Seq[(DefenseDivision, SquadDefendBase)]): Seq[Squad] = {
    ?(squadsDefending.nonEmpty,
      squadsDefending.view.map(_._2),
      Maff.maxBy(Maff.orElse(
          With.blackboard.basesToHold(),
          With.geography.ourBasesAndSettlements))(_.economicValue())
        .map(GetDefenseBase(_))
        .map(tactician.defenseSquads)
        .toSeq)
  }
  private def pullDefenseWorkers(squadsDefending: Seq[(DefenseDivision, SquadDefendBase)]): Unit = {
    // Pull defense workers after army assignment, before gathering claims the remainder.
    // Skipped without our own bases (ourBasesAndSettlements assumes they exist).
    if (With.geography.ourBases.nonEmpty) {
      (With.squads.next.collect { case squad: SquadDefendBase => squad } ++
        With.geography.ourBasesAndSettlements.map(GetDefenseBase(_)).distinct.map(tactician.defenseSquads))
        .distinct.foreach(squad => squad.recruitWorkers(squadsDefending.filter(_._2 == squad).flatMap(_._1.enemiesOuter).distinct))
    }
  }
  private def attachSCVs(): Unit = {
    // SCVs for Terran attacks
    if (With.self.isTerran) {
      val workers = MacroCounter.countOursComplete(Terran.SCV)
      val jobs    = With.geography.ourBases.view.map(b => 2 * b.minerals.length + 3 * b.gas.length).sum + 3
      var excess  = workers - jobs

      With.squads.next.foreach(squad =>
        if ( ! squad.vicinity.metro.exists(_.isOurs) || squad.engagedUpon || squad.engagingOn) {
          val bcs     = squad.lock.units.count(Terran.Battlecruiser)
          val tanks   = squad.lock.units.count(IsTank)
          val valks   = squad.lock.units.count(Terran.Valkyrie)
          val others  = squad.lock.units.count(_.isAny(Terran.Vulture, Terran.Goliath, Terran.Wraith))
          val scvsMin = 3 * bcs + tanks + valks
          val scvsMax = scvsMin + tanks + valks + (4 + others) / 5
          val scvs    = Maff.clamp(scvsMax, scvsMin, excess)
          squad
            .scvLock
            .setPreference(PreferClose(squad.vicinity))
            .setCounter(CountUpTo(scvs))
            .acquire()
          excess -= squad.scvLock.units.size
        })
    }
  }
}
