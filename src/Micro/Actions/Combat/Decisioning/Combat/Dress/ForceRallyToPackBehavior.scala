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
 * Force-rally to pack (owner order, the squad never splits): a hull
 * past five tiles of the fighting front, or mateless past one tile
 * with the local duel below fifty hot, walks the front - second only
 * to survival and retreat, ahead of every attack. A hull inside its
 * formation station is in formation - no walk. No contact exemption:
 * a lone blade trading alone donates the ball while the pack fights
 * without it. Rally, never retreat. Home is the hull's own station
 * when formed, else the front - the median of cooling packmates,
 * the centroid only when nobody fights - the same destination the
 * march leg walks (rule 11), so the phases never disagree.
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
    // Committed hulls already stood down above (baseless maps commit
    // every warrior), so this gate reads the same on every map.
    if (Protoss.HighTemplar(unit) && SquadRally.shouldPush(unit.energy)) return false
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

    // Recall destination (owner order, BetaStar ball): own station
    // when formed, the fighting-front anchor only when slotless -
    // the walk home ends spread over the formation, never stacked
    // on one pixel.
    val anchor = PackCohesion.recallDestination(squad, unit)
    val distTiles = unit.pixelDistanceCenter(anchor) * Maff.inv32
    // Pack cohesion (owner order, the squad never splits): the one
    // hard-recall verdict, same latch the march leg ticks on the same
    // anchor - a hull past five tiles of the anchor, or with no
    // squadmate inside a tile and a half, walks the fighting front
    // instead of dueling alone, above attack orders, never above the
    // survival and retreat frames above. The row names
    // the walk for the trace; the latch owns the frame.
    val nearestMateTiles = squad.units.view.filter(o => o != unit && o.alive && o.unitClass.isWarrior)
      .map(o => unit.tileDistanceCenter(o.pixel)).reduceOption(_ min _)
      .getOrElse(Double.PositiveInfinity)
    val inSlot = unit.stationEngage.exists(station => unit.pixelDistanceCenter(station) * Maff.inv32 <= PackCohesion.slotExemptTiles)
    val localAdvantage = unit.combatEval() * 100.0
    // A hittable enemy already inside weapon reach owns the frame
    // (owner order, BetaStar): standing hulls swing, never rally-walk
    // with their backs turned - the kernel row stands down here and
    // the duel stages (and the standing swing above them) take it.
    val hasTargetInRange = unit.matchups.targetsInRange.nonEmpty
    if (PackCohesion.holdRejoin(
      unit.id,
      retreating = combat.shouldRetreat,
      inSlot,
      distTiles,
      nearestMateTiles,
      localAdvantage,
      hasTargetInRange = hasTargetInRange)) {
      PackCohesion.row(
        retreating = combat.shouldRetreat,
        inSlot,
        distTiles,
        nearestMateTiles,
        localAdvantage,
        hasTargetInRange = hasTargetInRange)
      unit.agent.act("CoherePack")
      unit.agent.toAttack = None
      unit.agent.toAttackSource = ""
      unit.agent.forceTo(anchor)
      Commander.move(unit)

      return true
    }

    false
  }
}
