package Micro.Actions.Basic

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Time.Seconds

object Cancel extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.unitClass.isBuilding || unit.isAny(Zerg.LurkerEgg, Zerg.Egg, Zerg.Cocoon)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = {
    val maximumCannonRushBuilding = With.blackboard.cannonRushMaximum() && unit.isAny(Protoss.Pylon, Protoss.PhotonCannon)
    if ( ! maximumCannonRushBuilding && With.framesSince(unit.frameDiscovered) < Seconds(5)()) return false

    // Redundant check to spare performance on .trainee()
    if (With.blackboard.toCancel().nonEmpty) {
      if ( ! unit.complete && With.blackboard.toCancel().contains(unit.unitClass)) {
        return true
      }

      if (unit.trainee.exists(t => With.blackboard.toCancel().contains(t.unitClass))) {
        return true
      }

      if (unit.upgradeProducing.exists(With.blackboard.toCancel().contains)) {
        return true
      }

      if (unit.techProducing.exists(With.blackboard.toCancel().contains)) {
        return true
      }
    }

    lazy val unpowered        = unit.unitClass.requiresPsi && ! unit.powered
    lazy val framesCutoff     = 48 + With.reaction.agencyAverage
    lazy val framesToLive     = unit.matchups.framesToLive
    lazy val framesToFinish   = Maff.vmax(unit.remainingTechFrames, unit.remainingUpgradeFrames, unit.remainingTrainFrames)
    lazy val doomed           = unit.hitPoints < unit.unitClass.maxHitPoints && framesToLive < framesCutoff && (unit.damageQueue.nonEmpty || unit.matchups.threatsInRange.exists(_.presumptiveTarget.contains(unit)))
    lazy val willNeverFinish  = unit.matchups.threatsInRange.nonEmpty && framesToLive < framesToFinish
    lazy val canCancel        = unit.isAny(_.unitClass.isBuilding, Zerg.LurkerEgg, Zerg.Egg, Zerg.Cocoon) // Performance hack to avoid accessing .training, etc.
    lazy val producing        = unit.training || unit.upgrading || unit.teching
    lazy val beingBorn        = unit.remainingCompletionFrames > 0
    lazy val shouldCancel     = unpowered || beingBorn || (producing && willNeverFinish)

    val output = (
      canCancel
      && (doomed || unpowered)
      && shouldCancel
    )

    output
  }
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = {
    val maximumCannonRushBuilding = With.blackboard.cannonRushMaximum() && unit.isAny(Protoss.Pylon, Protoss.PhotonCannon)
    if ( ! maximumCannonRushBuilding && With.framesSince(unit.frameDiscovered) < Seconds(5)()) return false

    // Redundant check to spare performance on .trainee()
    if (With.blackboard.toCancel().nonEmpty) {
      if ( ! unit.complete && With.blackboard.toCancel().contains(unit.unitClass)) {
        return true
      }

      if (unit.trainee.exists(t => With.blackboard.toCancel().contains(t.unitClass))) {
        return true
      }

      if (unit.upgradeProducing.exists(With.blackboard.toCancel().contains)) {
        return true
      }

      if (unit.techProducing.exists(With.blackboard.toCancel().contains)) {
        return true
      }
    }

    lazy val unpowered        = unit.unitClass.requiresPsi && ! unit.powered
    lazy val framesCutoff     = 48 + With.reaction.agencyAverage
    lazy val framesToLive     = unit.matchups.framesToLive
    lazy val framesToFinish   = Maff.vmax(unit.remainingTechFrames, unit.remainingUpgradeFrames, unit.remainingTrainFrames)
    lazy val doomed           = unit.hitPoints < unit.unitClass.maxHitPoints && framesToLive < framesCutoff && (unit.damageQueue.nonEmpty || unit.matchups.threatsInRange.exists(_.presumptiveTarget.contains(unit)))
    lazy val willNeverFinish  = unit.matchups.threatsInRange.nonEmpty && framesToLive < framesToFinish
    lazy val canCancel        = unit.isAny(_.unitClass.isBuilding, Zerg.LurkerEgg, Zerg.Egg, Zerg.Cocoon) // Performance hack to avoid accessing .training, etc.
    lazy val producing        = unit.training || unit.upgrading || unit.teching
    lazy val beingBorn        = unit.remainingCompletionFrames > 0
    lazy val shouldCancel     = unpowered || beingBorn || (producing && willNeverFinish)
    
    val output = (
      canCancel
      && (doomed || unpowered)
      && shouldCancel
    )
    
    output
  }
  
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Every actual cancel lands in the log with its progress: repeated
    // cancels of the same morphing base are the order/cancel saw, and
    // the count per game answers whether the veto holds the line.
    if ( ! unit.complete && unit.isAny(_.unitClass.isBuilding)) {
      val total = unit.unitClass.buildFrames
      val pct = if (total > 0) 100 * (total - unit.remainingCompletionFrames) / total else 0
      With.logger.debug(s"CancelBuilding ${unit.unitClass} #${unit.id} at ${unit.pixel} $pct% frame=${With.frame}")
    }
    Commander.cancel(unit)
    UnitControl.Claimed
  }
}

