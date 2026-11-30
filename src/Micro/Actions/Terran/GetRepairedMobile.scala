package Micro.Actions.Terran

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Action
import Micro.Actions.Combat.Tactics.Potshots.Potshot
import Micro.Agency.Commander
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object GetRepairedMobile extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.unitClass.isMechanical && ! unit.unitClass.isBuilding && ! unit.loaded && unit.loadedUnits.isEmpty
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Terran)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = (
    With.self.isTerran
    && unit.unitClass.isMechanical
    && ! unit.unitClass.isBuilding
    && ! unit.sieged
    && ! unit.agent.commit
    && ! unit.loaded
    && ! With.yolo.active
    && unit.loadedUnits.isEmpty
    && {
      var interested = unit.hitPoints < unit.unitClass.maxHitPoints
      interested &&= unit.healers.nonEmpty || (unit.base.exists(_.isOurs) && unit.matchups.pixelsToThreatRange.exists(_ < 256))
      interested ||= unit.hitPoints <= unit.unitClass.repairThreshold
      interested
    }
    && (unit.matchups.targetsInRange.nonEmpty || unit.matchups.threatsInRange.isEmpty))
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    With.self.isTerran
    && unit.unitClass.isMechanical
    && ! unit.unitClass.isBuilding
    && ! unit.sieged
    && ! unit.agent.commit
    && ! unit.loaded
    && ! With.yolo.active
    && unit.loadedUnits.isEmpty
    && {
      var interested = unit.hitPoints < unit.unitClass.maxHitPoints
      interested &&= unit.healers.nonEmpty || (unit.base.exists(_.isOurs) && unit.matchups.pixelsToThreatRange.exists(_ < 256))
      interested ||= unit.hitPoints <= unit.unitClass.repairThreshold
      interested
    }
    && (unit.matchups.targetsInRange.nonEmpty || unit.matchups.threatsInRange.isEmpty))

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    if (unit.unready) return UnitControl.Declined

    var repairGoal: Option[Pixel] = None
    var repairUnit: Option[FriendlyUnitInfo] = None

    lazy val squire     = Maff.minBy(unit.healers)(h => unit.pixelDistanceTravelling(h.pixel))
    lazy val fieldMedic = Maff.minBy(unit.squad.view.flatMap(_.units.view.filter(u => Terran.SCV(u) && u.squadIntent.toHeal.forall(h => h == unit || (h.hitPoints >= h.unitClass.maxHitPoints && h.healers.length > 1)))))(scv => unit.pixelDistanceTravelling(scv.pixel))
    lazy val hospital   = Maff.minBy(With.geography.ourBases.filter(_.ourUnits.exists(Terran.SCV)))(b => unit.pixelDistanceTravelling(b.heart))

    if (squire.isDefined) {
      repairGoal = squire.map(_.pixel)
      repairUnit = squire.flatMap(_.friendly)
    } else if (fieldMedic.isDefined) {
      repairGoal = fieldMedic.map(_.pixel)
      repairUnit = fieldMedic
    } else if (hospital.isDefined) {
      repairGoal = hospital.map(b => {
        val from = b.townHallArea.center
        b.exitNow
          .map(_.pixelCenter)
          .map(exit => from.project(exit, Math.min(from.pixelDistance(exit) - 32 * 6, 32 * 8)).walkablePixel)
          .getOrElse(b.heart.center)
        })
      repairGoal.foreach(goal => {
        if (unit.pixelDistanceCenter(goal) < 128) {
          repairUnit = Maff.minBy(hospital.get.ourUnits.view
            .flatMap(_.friendly)
            .filter(u =>
              u.squadIntent.toGather.isDefined
              && u.squadIntent.toHeal.forall(unit==)))(scv =>
            scv.pixelDistanceTravelling(unit.pixel))
        }
      })
    }

    repairGoal.foreach(unit.agent.station.set)
    repairUnit.foreach(With.coordinator.healing.heal(_, unit))

    if (repairGoal.isDefined) {
      unit.squadIntent.setCanFight(false)
      unit.agent.decideFight(false, "GetRepaired")
    }

    squire.filter(_.inRangeToAttack(unit)).foreach(s => {
      if (Terran.SCV(unit) && s.hitPoints < s.unitClass.maxTotalHealth) {
        Commander.repair(unit, s)
      } else {
        Potshot.delegate(unit)
        if (unit.ready) {
          if (Terran.SiegeTankUnsieged(unit) && Terran.SiegeMode()) {
            Commander.useTech(unit, Terran.SiegeMode)
          }
          Commander.hold(unit)
        }
      }
    })
    UnitControl.claimedIf(! unit.ready)
  }
}
