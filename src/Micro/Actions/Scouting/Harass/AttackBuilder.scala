package Micro.Actions.Scouting.Harass

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?
import bwapi.Race

object AttackBuilder extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canAttack
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = {
    lazy val scaries = scaryThreats(unit)
    lazy val targets = disruptableBuilders(unit)
    (unit.canAttack
      && unit.squadIntent.canFight
      && With.scouting.enemyMainFullyScouted
      && With.enemies.exists(_.raceCurrent == Race.Terran)
      && targets.nonEmpty
      && scaries.size < 2
      && (scaries.isEmpty || (unit.totalHealth > 5 && targets.exists(_.totalHealth < unit.totalHealth))))
  }
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  override def allowed(unit: FriendlyUnitInfo): Boolean = {
    lazy val scaries = scaryThreats(unit)
    lazy val targets = disruptableBuilders(unit)
    (unit.canAttack
      && unit.squadIntent.canFight
      && With.scouting.enemyMainFullyScouted
      && With.enemies.exists(_.raceCurrent == Race.Terran)
      && targets.nonEmpty
      && scaries.size < 2
      && (scaries.isEmpty || (unit.totalHealth > 5 && targets.exists(_.totalHealth < unit.totalHealth))))
  }
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    unit.agent.toAttack = Maff.maxBy(disruptableBuilders(unit))(t => unit.targetScore(t) * ?(t.orderTarget.exists(_.unitClass.isGas), 0.1, 1.0))
    Commander.attack(unit)
    UnitControl.claimedIf(! unit.ready)
  }

  private def scaryThreats(unit: FriendlyUnitInfo): Iterable[UnitInfo] = {
    unit.matchups.threats.view.filter(t => t.pixelsToGetInRange(unit) < 64 && ! t.constructing)
  }

  private def disruptableBuilders(unit: FriendlyUnitInfo): Iterable[UnitInfo] = {
    unit.matchups.enemies.filter(e => Terran.SCV(e) && e.constructing)
  }
}
