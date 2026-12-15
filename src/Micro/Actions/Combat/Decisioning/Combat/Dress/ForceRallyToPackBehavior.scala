package Micro.Actions.Combat.Decisioning.Combat.Dress

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{SquadRally, StickEarlyArmy, SuicideMission}
import Utilities.?

/**
 * Force-rally to pack (owner order, Crona scatter): a scattered hull
 * past eight tiles from the pack centroid with fewer than two warrior
 * mates inside four tiles walks the centroid - second only to survival
 * and retreat, ahead of every attack. No contact exemption: a lone
 * blade trading alone donates the ball while the pack fights without
 * it. Rally, never retreat.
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

    val centroid = ?(unit.flying, squad.centroidAir, squad.centroidGround)
    val distTiles = unit.pixelDistanceCenter(centroid) * Maff.inv32
    // StickEarlyArmy (owner order, Crona scatter): while the army is
    // small a blade past two tiles and a gun past eight walk the
    // centroid instead of dueling alone - above attack orders, never
    // above the survival and retreat frames above.
    val warriorsOut = With.units.ours.count(o => o.alive && o.unitClass.isWarrior)
    if (StickEarlyArmy.sticksZealot(Protoss.Zealot(unit), warriorsOut, distTiles) ||
      StickEarlyArmy.recallsDragoon(Protoss.Dragoon(unit), warriorsOut, distTiles)) {
      unit.agent.act("StickEarlyArmy")
      unit.agent.toAttack = None
      unit.agent.toAttackSource = ""
      unit.agent.forceTo(centroid)
      Commander.move(unit)

      return true
    }
    val matesNear4 = squad.units.count(o => o != unit && o.alive && o.unitClass.isWarrior &&
      unit.tileDistanceCenter(o.pixel) <= SquadRally.forceRallyMateTiles)
    if ( ! SquadRally.forceRallyPack(distTiles, matesNear4, retreating = combat.shouldRetreat)) return false

    unit.agent.act("ForceRallyToPack")
    unit.agent.toAttack = None
    unit.agent.toAttackSource = ""
    unit.agent.forceTo(centroid)
    Commander.move(unit)

    true
  }
}
