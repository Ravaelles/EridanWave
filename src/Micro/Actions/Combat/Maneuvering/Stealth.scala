package Micro.Actions.Combat.Maneuvering

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.WoundMargin
import Micro.Actions.Action
import Micro.Actions.Combat.Tactics.Potshots.Potshot
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Time.Seconds
import Utilities.?

object Stealth extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = (
    unit.cloaked
    && unit.canMove
    && unit.squadIntent.canFlee
    && ! With.yolo.active
    && ! unit.presumptiveTarget.exists(_.base.exists(_.owner.isUs))
    && ! unit.alliesBattle.exists(Protoss.Arbiter)
    && unit.matchups.enemies.exists(e => e.complete && ! e.unitClass.isWorker && e.attacksAgainst(unit) > 0))
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.cloaked
    && unit.canMove
    && unit.squadIntent.canFlee
    && ! With.yolo.active
    && ! unit.presumptiveTarget.exists(_.base.exists(_.owner.isUs))
    && ! unit.alliesBattle.exists(Protoss.Arbiter)
    && unit.matchups.enemies.exists(e => e.complete && ! e.unitClass.isWorker && e.attacksAgainst(unit) > 0))
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    lazy val impendingTurret = unit.matchups.enemies.exists(e =>
      Protoss.PhotonCannon(e)
      && unit.pixelDistanceEdge(e) + unit.topSpeed * e.remainingCompletionFrames < e.unitClass.sightPixels + 48
      && unit.pixelDistanceEdge(e) > Protoss.Probe.dimensionMax)
    lazy val nearDetectionRange = unit.tileArea.expand(2, 2).tiles.exists(With.grids.enemyDetection.inRange)
    // Wounded Templars give mobile detectors extra room: a revealed healthy
    // hull can tank the escape, a bleeding one dies, so the berth grows to
    // eight tiles at full wounds.
    lazy val woundBerthPixels = ?(Protoss.DarkTemplar(unit), WoundMargin(0.0, 8.0).pixels(unit.woundPercent()), 0.0)
    lazy val nearMobileDetector = unit.matchups.groupVs.detectors.exists(u =>
      u.pixelDistanceEdge(unit) < u.sightPixels + u.topSpeed * Seconds(8)() + woundBerthPixels)
    if ( ! unit.effectivelyCloaked || nearDetectionRange || nearMobileDetector || impendingTurret) {
      Potshot.delegate(unit)
      Retreat.delegate(unit)
    }
    UnitControl.claimedIf(! unit.ready)
  }
}
