package Micro.Actions.Scouting.Harass

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Zerg
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Harass4PoolWorkers extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.agent.isScout &&
      unit.totalHealth > 5 &&
      With.enemies.exists(_.isZerg) &&
      With.fingerprints.fourPool() &&
      ! unit.matchups.threats.exists(t => Zerg.Zergling(t) && t.pixelsToGetInRange(unit) < 320) &&
      unit.matchups.threats.count(t => Zerg.Drone(t) && t.pixelDistanceEdge(unit) < 48 && t.totalHealth >= unit.totalHealth) < 2
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.agent.isScout
    && unit.totalHealth > 5
    && With.enemies.exists(_.isZerg)
    && With.fingerprints.fourPool()
    && ! unit.matchups.threats.exists(t => Zerg.Zergling(t) && t.pixelsToGetInRange(unit) < 320)
    && unit.matchups.threats.count(t => Zerg.Drone(t) && t.pixelDistanceEdge(unit) < 48 && t.totalHealth >= unit.totalHealth) < 2)

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    val target = Maff.minBy(unit.matchups.targets.filter(Zerg.Drone))(_.pixelDistanceEdge(unit)).filter(_.orderTarget.exists(_.unitClass.isMinerals))

    if (target.isDefined) {
      unit.agent.toAttack = target
      Commander.attack(unit)
    }
    UnitControl.claimedIf(! unit.ready)
  }
}
