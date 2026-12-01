package Micro.Actions.Combat.Decisioning.Formation

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Formation.{AdjustLine, ZealotsBehindGoons}
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Zealots behind goons (owner order: blades never trade into hydra
 * range alone): while no enemy melee presses any squad Dragoon, blades
 * hold two tiles behind the foremost Dragoon instead of dueling
 * hydras they cannot touch - unupgraded legs donate themselves to a
 * kiting gunline, and the line needs its flank, not a solo duel.
 * Same approach as AdjustLine (one verdict reads the gaps, one leg
 * walks back to anchor-minus-tolerance), only the anchor differs:
 * the foremost Dragoon, not the pack average. Exceptions (own gate
 * below, same order): blades that ARE the army and local overmatch
 * fight; attacking blades keep their duel like on the leash.
 * Slotless dress exception (rule 9): the hold point is pack-relative
 * (anchor-minus-tolerance off the foremost Dragoon), never a free map
 * point; formation slots stay untouched. Hold inside the 2.0 edge,
 * step back outside it - the edge is sharp until a game shows a
 * hold/step flap.
 */
object ZealotsBehindGoonsBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Hydra armies only: the doctrine answers hydras, everywhere else
    * the old legs own the blades. */
  private def hydrasOut(foes: Seq[UnitInfo]): Boolean =
    foes.exists(Zerg.Hydralisk)

  /** Foremost Dragoon by gap to its own nearest detected foe, with
    * the gap - the anchor the line dresses two tiles behind. */
  private def anchorDragoon(dragoons: Seq[FriendlyUnitInfo]): Option[(FriendlyUnitInfo, Double)] = {
    val gaps = dragoons.flatMap(d =>
      Maff.minBy(d.matchups.threats.view.filter(t =>
        t.likelyStillThere && t.unitClass.isWarrior))(d.pixelDistanceEdge(_))
        .map(foe => (d, d.pixelDistanceEdge(foe) * Maff.inv32)))
    gaps.sortBy(_._2).headOption
  }

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Zealot(unit)) return false

    val squad = unit.squad.getOrElse(return false)
    val dragoons = squad.units.view.filter(u => u.alive && Protoss.Dragoon(u)).toSeq
    if (dragoons.isEmpty) return false

    if ( ! hydrasOut(With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)) return false

    // Pressed Dragoons brawl with the pack: melee on any gun is the
    // pack fight, never a hold-back - the blades answer with everyone.
    val dragoonPressed = dragoons.map(d =>
      d.matchups.threatsInPixels(ZealotsBehindGoons.meleePressTiles * 32.0).exists(t =>
        t.likelyStillThere && t.unitClass.melee))
    if ( ! ZealotsBehindGoons.pressFree(dragoonPressed)) return false

    // Exceptions, cheapest first: blades that are the army, then the
    // local odds. Both fight; everything else holds behind the guns.
    // Pack-local skim in the shared window (packRadiusTiles == pushLocalTiles,
    // pinned equal): the pack's own odds, not the map's.
    val warriors = squad.units.count(u => u.alive && u.unitClass.isWarrior)
    val blades = squad.units.count(u => u.alive && Protoss.Zealot(u))
    if (ZealotsBehindGoons.bladeMajority(blades, warriors)) return false

    val (wallUs, wallFoe) = Tactic.Squads.Decisions.MarchDress.localSkim(unit, squad.units)
    if (ZealotsBehindGoons.outmatches(wallUs, wallFoe)) return false

    // Static push (owner order): inside ten tiles of enemy buildings with
    // local advantage the blades fight instead of holding behind the guns
    // - the hold would walk the fight away from the wall it came to breach.
    // Same decider as the AdjustLine fallback above, so the two legs never
    // disagree at the wall. Weaker bar than the open-field overmatch: even
    // odds push at the wall, the double needs open ground.
    // Scan is the shared wallScan: same filters the leg ran inline.
    // Tanks gate the push (owner order): a covered wall waits for the
    // maxed army or an explicit forced fight, never pushes on odds.
    val shellTiles =
      Micro.Actions.Combat.Maneuvering.ArtilleryKeepOff.nearestShellTiles(unit)
    val (breakDragoons, breakTanks) = Tactic.Squads.Decisions.CanBreakThroughTanks.counts()
    if (Tactic.Squads.Decisions.MarchDress.shouldPushThrough(
      Tactic.Squads.Decisions.MarchDress.nearestEnemyBuildingTiles(unit),
      wallUs, wallFoe) &&
      Tactic.Squads.Decisions.CanBeatTanksDefence.check(
        With.self.supplyUsed200,
        Tactic.Squads.Decisions.CanBeatTanksDefence.forcedToFightUnit(unit),
        shellTiles, breakDragoons, breakTanks)) return false

    // Anchor on the foremost Dragoon; without a detected foe there is
    // no line to hold - fall through instead of posing at ghosts.
    val foe = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.unitClass.isWarrior))(unit.pixelDistanceEdge(_)).getOrElse(return false)
    val anchor = anchorDragoon(dragoons).getOrElse(return false)
    val ownTiles = unit.pixelDistanceEdge(foe) * Maff.inv32
    if ( ! AdjustLine.shouldYield(ownTiles, anchor._2, ZealotsBehindGoons.behindTiles)) {
      unit.agent.act("ZealotsBehindGoons")
      Commander.hold(unit)

      return true
    }

    val stepped = unit.pixel.project(foe.pixel, -AdjustLine.fallbackTiles(ownTiles, anchor._2, ZealotsBehindGoons.behindTiles) * 32.0).walkablePixel
    unit.agent.act("ZealotsBehindGoons")
    unit.agent.forceTo(stepped)
    Commander.move(unit)

    true
  }
}
