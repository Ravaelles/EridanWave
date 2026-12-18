package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Worker building defense (owner order, Steamhammer early
 * ling attack): when the army is weak (two combat units or
 * fewer), workers swarm the ORDINARY enemy units working our
 * buildings - drive them off the pylon instead of gathering
 * through the chew or fleeing past it. Dark Templars are
 * never this leg's target (WorkerAvoidDT owns blades).
 * Sits right behind WorkerAvoidDT in Gather and Fight.
 */
object WorkerDefendBuildings extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWorker

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWorker && weakArmy(combatUnitsNow)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Building defense radius, in edge tiles (owner order):
    * an enemy warrior this close to any of our buildings is
    * working it - the swarm answers. */
  val buildingTiles: Double = 6.0

  /** Weak-army bar, in combat units (owner order): at or
    * below this the workers themselves are the defense. */
  val weakArmyMaxCombatUnits: Int = 2

  /** Weak army (pure count for the suite). */
  def weakArmy(combatUnits: Int): Boolean = combatUnits <= weakArmyMaxCombatUnits

  /** Should defend (pure flags/tiles for the suite): weak
    * army, ordinary attacker (never a Templar), inside the
    * building radius. */
  def shouldDefend(combatUnits: Int, enemyTilesToBuilding: Double, targetIsDarkTemplar: Boolean): Boolean =
    weakArmy(combatUnits) && enemyTilesToBuilding <= buildingTiles && ! targetIsDarkTemplar

  private def combatUnitsNow: Int =
    With.units.ours.count(u => u.alive && u.unitClass.isWarrior)

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWorker) return false

    val combatUnits = combatUnitsNow
    if ( ! weakArmy(combatUnits)) return false

    val buildings = With.units.ours.view.filter(b => b.alive && b.unitClass.isBuilding)
    def edgeToBuilding(e: UnitInfo): Double =
      buildings.view.map(b => e.pixelDistanceEdge(b) * Maff.inv32)
        .foldLeft(Double.PositiveInfinity)((a, d) => math.min(a, d))
    // Shared pick: the ordinary attacker closest to our
    // buildings - every worker converges on the same target.
    val target = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.unitClass.isWarrior && ! Protoss.DarkTemplar(e) && unit.canAttack(e)))(edgeToBuilding)

    target.exists(t => shouldDefend(combatUnits, edgeToBuilding(t), Protoss.DarkTemplar(t)) && {
      unit.agent.act("WorkerDefendBuildings")
      unit.agent.toAttack = Some(t)
      unit.agent.toAttackSource = "WorkerDefendBuildings"
      Commander.attack(unit, t)
      true
    })
  }
}
