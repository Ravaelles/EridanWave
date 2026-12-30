package Micro.Actions.Scouting

import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Scout extends Action {
  
  /** Scout HP floor (owner order 2026-12-30): workers at or
    * below this total HP never scout or block construction -
    * a hurt probe trades its hull for information healthy
    * eyes gather better. Combat scouts are unaffected. */
  val scoutMinTotalHp: Int = 15

  /** Scout gate kernel (pure flags for the suite). */
  def scoutAllowedApplies(isScout: Boolean, isWorker: Boolean, totalHp: Int): Boolean =
    isScout && (! isWorker || totalHp > scoutMinTotalHp)

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    scoutAllowedApplies(unit.agent.isScout, unit.unitClass.isWorker, unit.totalHp)
  
  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    CannonRush(unit)
    PylonTrap(unit)
    FightWithZealot(unit)
    DroneWarfare(unit)
    Harass4PoolWorkers(unit)
    SabotageProxy(unit)
    KnockKnock(unit)
    PreserveScout(unit)
    ScoutPressureDepot(unit)
    AttackBuilder(unit)
    BlockConstruction(unit)
    Search(unit)
    SearchWhenBored(unit)
    Commander.move(unit)
  }
}
