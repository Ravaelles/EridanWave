package Micro.Actions.Basic

import Micro.Actions.UnitControl
import Lifecycle.With
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Time.Minutes

object Crack extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def isContainer: Boolean = true

  private def egg(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    unit.zone.units.find(u => ! u.flying && u.isNeutral && unit.canAttack(u))
  }

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.canAttack
    && ! unit.unitClass.melee
    && ! unit.isAny(Terran.SiegeTankSieged, Protoss.Reaver, Zerg.InfestedTerran)
    && With.frame > Minutes(5)()
    && With.frame < Minutes(12)() // For performance, mainly
    && ! unit.team.exists(_.engagedUpon)
    && unit.base.exists(_.isOurs)
    && unit.matchups.framesOfSafety > unit.cooldownMaxGround
    && unit.pixelDistanceCenter(unit.agent.destinationFinal()) < unit.pixelRangeMax
    && unit.readyForAttackOrder
    && egg(unit).isDefined)

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    unit.agent.toAttack = egg(unit)
    unit.agent.toAttackSource = "crack"
    Commander.attack(unit)
    UnitControl.Claimed
  }
}
