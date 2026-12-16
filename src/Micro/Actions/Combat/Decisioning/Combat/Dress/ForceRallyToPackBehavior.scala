package Micro.Actions.Combat.Decisioning.Combat.Dress

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{SquadRally, PackCohesion, SuicideMission}
import Tactic.Squads.MarchOrders

/**
 * Force-rally to pack (owner order, Crona scatter): a scattered hull
 * past eight tiles from the fighting front with fewer than two warrior
 * mates inside four tiles walks the front - second only to survival
 * and retreat, ahead of every attack. No contact exemption: a lone
 * blade trading alone donates the ball while the pack fights without
 * it. Rally, never retreat. The front is the median of cooling
 * packmates, the centroid only when nobody fights - the same anchor
 * the march leg walks (rule 11), so the phases never disagree.
 */
object ForceRallyToPackBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    Micro.Actions.UnitSubsets.LineArmy.contains(unit.unitClass) && ! unit.loaded
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Micro.Actions.UnitSubsets.LineArmy.contains(unit.unitClass) && ! unit.loaded
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val squad = unit.squad.getOrElse(return false)
    if (unit.agent.isScout || unit.agent.commit || With.yolo.active || SuicideMission.held(unit)) return false
    // Solo doctrines keep today's feet: the Reaver ferry and lone blades
    // never rally home on anyone's order.
    if (Protoss.Reaver(unit) || Protoss.DarkTemplar(unit)) return false
    if ( ! Micro.Actions.UnitSubsets.LineArmy.contains(unit.unitClass)) return false
    if (unit.loaded || ! unit.canMove) return false
    // Loaded casters hold the front, never rejoin it: yanking a
    // near-double-cast Templar back to the centroid every other frame
    // means it never reaches storm range in the first place.
    // Ladder only, like the push itself - UMS keeps today's legs.
    if ( ! With.umsMode && Protoss.HighTemplar(unit) && SquadRally.shouldPush(unit.energy)) return false
    // A committed cast walks its own pixel: the escort marches the walk
    // instead of dragging the hull home mid-cast.
    if (unit.agent.spellIntent.isDefined) return false
    // Retreating hulls walk their own way out, never the centroid -
    // rallying into the line just left feeds the guns just fled.
    if (combat.shouldRetreat) return false
    // Overwhelming attack (owner order, BetaStar last-base grind): at
    // crushing global odds the march walks straight at the enemy and
    // attacks - the march reads the same bar, so a rallying duel would
    // fight its own phase over the feet every frame. The local retreat
    // still owns bad duels, so hulls fall back instead of feeding.
    if (MarchOrders.overwhelmingAttack(unit)) return false

    val anchor = PackCohesion.rallyAnchor(squad, unit)
    val distTiles = unit.pixelDistanceCenter(anchor) * Maff.inv32
    // Pack cohesion (owner order, Crona scatter): the one hard-recall
    // verdict, same latch the march leg ticks on the same anchor - a
    // scattered blade or gun walks the fighting front instead of
    // dueling alone, above attack orders, never above the survival and
    // retreat frames above. The row names
    // the walk for the trace; the latch owns the frame.
    val warriorsOut = With.units.ours.count(o => o.alive && o.unitClass.isWarrior)
    val matesNear4 = PackCohesion.countNear(unit, squad.units.view.filterNot(_ == unit), PackCohesion.lonelyMateTiles)
    val zealotBlades = squad.units.view.filter(o => o.alive && Protoss.Zealot(o)).toSeq
    val distZealotMateTiles = zealotBlades.view.filterNot(_ == unit)
      .map(o => unit.tileDistanceCenter(o.pixel)).reduceOption(_ min _)
      .getOrElse(Double.PositiveInfinity)
    val friendNear5 = PackCohesion.countNear(unit, squad.units, PackCohesion.brawlTiles)
    val foeNear5 = PackCohesion.countNear(unit, unit.matchups.enemies, PackCohesion.brawlTiles)
    val matesNear15 = PackCohesion.countNear(unit, squad.units, PackCohesion.companyTiles)
    if (PackCohesion.holdRejoin(
      unit.id,
      Protoss.Zealot(unit),
      Protoss.Dragoon(unit),
      warriorsOut,
      distTiles,
      matesNear4,
      retreating = combat.shouldRetreat,
      zealotBlades.size,
      distZealotMateTiles,
      ladderOnly = ! With.umsMode,
      foeNear5,
      friendNear5,
      matesNear15)) {
      val row = PackCohesion.row(
        Protoss.Zealot(unit),
        Protoss.Dragoon(unit),
        warriorsOut,
        distTiles,
        matesNear4,
        retreating = combat.shouldRetreat,
        zealotBlades.size,
        distZealotMateTiles,
        ladderOnly = ! With.umsMode,
        foeNear5,
        friendNear5,
        matesNear15)
      unit.agent.act(if (row.contains("stick")) "StickEarlyArmy" else if (row.contains("chain")) "ChainRecall" else if (row.contains("overmatched")) "OvermatchedRecall" else "ForceRallyToPack")
      unit.agent.toAttack = None
      unit.agent.toAttackSource = ""
      unit.agent.forceTo(anchor)
      Commander.move(unit)

      return true
    }

    false
  }
}
