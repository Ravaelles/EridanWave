package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Base defense vs Dark Templar (owner order, BetaStar f8219
 * flap): a VISIBLE enemy Templar working our buildings is
 * attacked at top priority by every warrior whose gun is
 * cooling - never dodged, never left to formation dress
 * trading frames while the blade swings. Workers keep the
 * dodge below this leg (they cannot answer back); a blade
 * nobody can see cannot be ordered onto at all, so memory
 * alone never claims the frame.
 */
object DefendBaseFromDT extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    appliesToUnit(unit) && gunCooling(unit.cooldownLeft)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Blade range from our buildings, in edge tiles (owner
    * order): inside this of any of our buildings the Templar
    * is at the mineral line, not crossing the map. */
  val buildingTiles: Double = 4.0

  /** Cooling gun, in frames (owner order): at or past this
    * many cooldown frames left, the warrior attacks the blade
    * by the buildings instead of answering it with the dodge -
    * the band the dodge used to flee on, flipped at home. */
  val cooldownFrames: Int = 6

  /** Blade by the buildings (pure tiles for the suite). */
  def nearBuilding(edgeTiles: Double): Boolean =
    edgeTiles < buildingTiles

  /** Gun cooling (pure cooldown for the suite). */
  def gunCooling(cooldownLeft: Int): Boolean =
    cooldownLeft >= cooldownFrames

  /** Attack read (pure flags/tiles for the suite): warrior,
    * visible blade, cooling gun, blade by the buildings. */
  def shouldAttack(isWarrior: Boolean, dtVisible: Boolean, cooldownLeft: Int, edgeTilesToBuilding: Double): Boolean =
    isWarrior && dtVisible && gunCooling(cooldownLeft) && nearBuilding(edgeTilesToBuilding)

  def act(unit: FriendlyUnitInfo): Boolean = {
    if ( ! appliesToUnit(unit)) return false

    val targets = With.units.enemy.view.filter(e =>
      e.alive && Protoss.DarkTemplar(e) && unit.canAttack(e) &&
        nearestBuildingEdgeTiles(e).exists(edge =>
          shouldAttack(unit.unitClass.isWarrior, e.visible, unit.cooldownLeft, edge)))
    val target = Maff.minBy(targets)(unit.pixelDistanceEdge(_))

    target.exists(dt => {
      unit.agent.act("DefendBaseFromDT")
      unit.agent.toAttack = Some(dt)
      unit.agent.toAttackSource = "DefendBaseFromDT"
      Commander.attack(unit, dt)
      true
    })
  }

  private def nearestBuildingEdgeTiles(dt: UnitInfo): Option[Double] =
    Maff.minBy(With.units.ours.view.filter(b => b.alive && b.unitClass.isBuilding))(dt.tileDistanceEdge(_))
      .map(dt.tileDistanceEdge(_))
}
