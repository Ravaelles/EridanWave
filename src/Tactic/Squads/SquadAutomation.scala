package Tactic.Squads

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Formation.{Formation, FormationStyleDisengage, FormationStyleGuard, Formations}
import Micro.Targeting.FiltersRequired.TargetFilterFocus
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?

import scala.collection.mutable.ArrayBuffer

object SquadAutomation {

  ///////////////
  // Targeting //
  ///////////////

  def target(squad: Squad): Unit = target(squad, ?(squad.fightConsensus, squad.vicinity, squad.homeConsensus))
  def target(squad: Squad, to: Pixel): Unit = squad.setTargets(SquadAutomation.rankedEnRoute(squad, to))

  def targetRaid(squad: Squad): Unit = targetRaid(squad, squad.vicinity)
  def targetRaid(squad: Squad, to: Pixel): Unit = {
    val unrankedTargets   = unrankedAround(squad, to)
    lazy val targetCombat = unrankedTargets.filter(t => t.isWorker || squad.canBeAttackedBy(t) || (t.unitClass.isStaticDefense && squad.units.exists(t.inRangeToAttack)))
    lazy val targetHall   = unrankedTargets.filter(_.unitClass.isTownHall)
    squad.setTargets(SquadAutomation.rankForArmy(squad, Maff.orElse(targetCombat, targetHall, unrankedTargets).toVector).sortBy( ! _.isWorker))
  }

  def rankForArmy(squad: Squad, targets: Vector[UnitInfo]): Vector[UnitInfo] = {
    targets.sortBy(t =>
        ?(t.visible,                                  0, 32 * 5)
      + ?(t.pixel == t.pixelObserved,                 0, 32 * 5)
      + ?(t.isWorker || squad.engagedUpon,  0, 32 * 5)
      + t.pixelDistanceCenter(squad.centroidKey)
      + t.pixelDistanceCenter(squad.vicinity))
  }

  def unrankedEnRouteTo(group: FriendlyUnitGroup, to: Pixel): Set[UnitInfo] = {
    val combatEnemiesInRoute = group.battleEnemies.filter(e =>
      ! Protoss.Interceptor(e)
      && e.likelyStillThere
      && group.canAttack(e)
      && (
        TargetFilterFocus.canTargetAsRoadblock(group, e)
        || e.matchups.engagingOn
        || (group.canBeAttackedBy(e)
          && ! e.unitClass.isBuilding
          && group.meanAttackerSpeed > 1.2 * e.topSpeed)))
    val around = unrankedAround(group, to)
    combatEnemiesInRoute ++ around
  }

  def unrankedAround(group: FriendlyUnitGroup, to: Pixel): Vector[UnitInfo] = {
    to.base.getOrElse(to.zone).enemies
      .filter(_.likelyStillThere)
      .filter(group.canAttack)
      .toVector
  }

  def rankedEnRoute(squad: Squad): Seq[UnitInfo] = rankedEnRoute(squad, squad.vicinity)
  def rankedEnRoute(squad: Squad, goalAir: Pixel): Seq[UnitInfo] = rankForArmy(squad, unrankedEnRouteTo(squad, goalAir).toVector)
  def rankedAround(squad: Squad): Seq[UnitInfo] = rankedAround(squad, squad.vicinity)
  def rankedAround(squad: Squad, goalAir: Pixel): Seq[UnitInfo] = rankForArmy(squad, unrankedAround(squad, goalAir))

  ////////////////
  // Formations //
  ////////////////

  def form(squad: Squad, from: Pixel, to: Pixel): ArrayBuffer[Formation] = {
    val output: ArrayBuffer[Formation] = ArrayBuffer.empty
    // If advancing, give a formation for forward movement
    if (squad.fightConsensus) {
      output += Formations.march(squad, to)
    }
    // Always include a disengagey formation for units that want to retreat/kite
    // Guard zone (owner order 2026-12-28): with a second base held the
    // guard formation takes the NATURAL zone - its exit is the
    // natural choke, where the ideal line stands in the original
    // PurpleWave shape (FormationZone slots covered by the edge
    // geometry). Guarding homeConsensus unconditionally anchored
    // the line at the main choke instead, leaving the natural
    // exposed whenever the army waited or defended. Same base-count
    // line as BaseHug's anchor shift; falls back to homeConsensus
    // on one base or with no held natural read.
    val guardPixel =
      if (With.geography.ourBases.size >= Micro.Actions.Combat.Decisionmaking.BaseHug.naturalAnchorMinBases)
        Information.Geography.Bases.natural.map(_.heart.center)
      else None
    // The branch reads the INTENDED guard zone (review fix): with
    // the forward natural guard, an army already standing at the
    // natural must also get the guard formation - comparing only
    // against homeConsensus missed it and disengaged back to main.
    val intendedGuard = guardPixel.orElse(Some(squad.homeConsensus))
    val guardZone     = intendedGuard.get.zone
    if ((squad.centroidKey.zone == guardZone || squad.centroidKey.zone == squad.homeConsensus.zone) && With.scouting.enemyThreatOrigin.zone != guardZone) {
      output += Formations.guard(squad, intendedGuard)
    } else {
      output += Formations.disengage(squad)
    }
    output
  }

  def send(squad: Squad, defaultRedoubt: Option[Pixel] = None): Unit = {
    sendUnits(squad, squad.unintended, defaultRedoubt)
  }

  def sendUnits(squad: Squad, units: Iterable[FriendlyUnitInfo], defaultReturn: Option[Pixel] = None): Unit = {
    units.foreach(unit => {
      lazy val finalTravel = getTravel(unit, squad, defaultReturn)
      lazy val finalReturn = getReturn(unit, squad, defaultReturn)
      // Hug terminus (owner order 2026-12-27, anchor refined
      // 2026-12-28): while BaseHug holds, the terminus is the hug
      // anchor itself - the main base heart on one base, the
      // natural choke once a second base is held (BaseHug.anchorFor)
      // - not the guard/home return that can drift. Falls back to
      // the return when no anchor exists.
      lazy val hugTerminus = Micro.Actions.Combat.Decisionmaking.BaseHug.anchorPixel.getOrElse(finalReturn)
      unit.intend(squad)
        .setTerminus(?(Micro.Actions.Combat.Decisionmaking.BaseHug.active, hugTerminus,
          ?(squad.fightConsensus, finalTravel, finalReturn)))
        .setRedoubt(finalReturn)
    })
  }

  def getReturn(unit: FriendlyUnitInfo, squad: Squad, defaultReturn: Option[Pixel] = None): Pixel = {
    // Rich-bank blanket (owner order 2027-01-01): at 1000+
    // minerals redoubt destinations never read formation
    // placements either - home/default return instead.
    val placed =
      if (Micro.Actions.Combat.Decisionmaking.Superiority.richMineralBan) None
      else squad.formations
        .find(f => f.style == FormationStyleGuard || f.style == FormationStyleDisengage)
        .filter(_.placements.contains(unit))
        .map(_.placements(unit))
    placed.orElse(defaultReturn).getOrElse(squad.homeConsensus)
  }

  def getTravel(unit: FriendlyUnitInfo, squad: Squad, defaultReturn: Option[Pixel] = None): Pixel =
    ?(squad.hasGround, None, Some(squad.vicinity))
      .orElse(
        // Rich-bank blanket (owner order 2027-01-01): at 1000+
        // minerals the travel terminus never reads a placement.
        ?(Micro.Actions.Combat.Decisionmaking.Superiority.richMineralBan, None,
          squad
            .formations
            .headOption
            .find(_.placements.contains(unit))
            .map(_.placements(unit))))
      .getOrElse(?(squad.fightConsensus && ! Micro.Actions.Combat.Decisionmaking.BaseHug.active, squad.vicinity, getReturn(unit, squad, defaultReturn)))

  //////////////////////
  // Full automation! //
  //////////////////////

  def targetAndSend(squad: Squad): Unit = targetAndSend(squad, from = squad.homeConsensus, to = squad.vicinity)
  def targetAndSend(squad: Squad, from: Pixel, to: Pixel): Unit = {
    target(squad)
    send(squad, defaultRedoubt = Some(from))
  }

  def targetFormAndSend(squad: Squad): Unit = targetFormAndSend(squad, from = squad.homeConsensus, to = squad.vicinity)
  def targetFormAndSend(squad: Squad, from: Pixel, to: Pixel): Unit = {
    target(squad)
    squad.formations = form(squad, from, to)
    send(squad, defaultRedoubt = Some(from))
  }

  def formAndSend(squad: Squad): Unit = formAndSend(squad, from = squad.homeConsensus, to = squad.vicinity)
  def formAndSend(squad: Squad, from: Pixel, to: Pixel): Unit = {
    squad.formations = form(squad, from, to)
    send(squad, defaultRedoubt = Some(from))
  }
}
