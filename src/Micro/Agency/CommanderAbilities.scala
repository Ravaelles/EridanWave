package Micro.Agency
import Lifecycle.With
import Mathematics.Points.{Pixel, Points, Tile}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.Techs.Tech
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Micro.Actions.BehaviorContract
/** See Commander: role-grouped delegates behind the facade. */
object CommanderAbilities extends BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  private[Micro] def buildScarab(unit: FriendlyUnitInfo, count: Int = 1): Unit = {
    if (unit.unready) return

    var queued = 0
    // The caller gates on needed > 0, so the loop normally issues; a lost
    // resource race may still issue nothing and claim the frame - rare,
    // and the ledger names it honestly.
    CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesScarab) {
      while (queued < count && unit.bwapiUnit.build(Protoss.Scarab.bwapiType)) queued += 1
      if (queued > 0) CommanderCore.sleep(unit)
    }
  }
  private[Micro] def buildInterceptor(unit: FriendlyUnitInfo): Unit = {
    if (unit.unready) return

    CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesInterceptor) {
      unit.bwapiUnit.build(Protoss.Interceptor.bwapiType)
      CommanderCore.sleep(unit)
    }
  }
  private[Micro] def cloak(unit: FriendlyUnitInfo, tech: Tech): Unit = {
    CommanderCore.leadFollower(unit, cloak(_, tech))
    if (unit.unready) return

    unit.agent.lastCloak = With.frame
    CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesCloak) {
      unit.bwapiUnit.cloak()
      CommanderCore.sleep(unit)
    }
  }
  private[Micro] def decloak(unit: FriendlyUnitInfo, tech: Tech): Unit = {
    CommanderCore.leadFollower(unit, decloak(_, tech))
    if (unit.unready) return

    CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesDecloak) {
      unit.bwapiUnit.decloak()
      CommanderCore.sleep(unit)
    }
  }
  private[Micro] def burrow(unit: FriendlyUnitInfo): Unit = {
    if (unit.unready) return

    CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesBurrow) {
      unit.bwapiUnit.burrow()
      CommanderCore.sleep(unit)
    }
  }
  private[Micro] def unburrow(unit: FriendlyUnitInfo): Unit = {
    if (unit.unready) return

    CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesUnburrow) {
      unit.bwapiUnit.unburrow()
      CommanderCore.sleep(unit)
    }
  }
  private[Micro] def lift(unit: FriendlyUnitInfo): Unit = {
    if (unit.unready) return

    CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesLift) {
      unit.bwapiUnit.lift()
      CommanderCore.sleep(unit)
    }
  }
  private[Micro] def land(unit: FriendlyUnitInfo, tile: Tile): Unit = {
    if (unit.unready) return

    val destination = unit.unitClass.tileArea.add(tile).center
    if (unit.pixelDistanceCenter(destination) > 2) {
      CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesLand) {
        unit.bwapiUnit.move(destination.bwapi)
        CommanderCore.sleep(unit)
      }
    } else {
      CommanderCore.issueOrder(unit, OrderIssuer.AbilitiesLand) {
        unit.bwapiUnit.land(tile.bwapi)
        CommanderCore.sleep(unit)
      }
    }
  }
}
