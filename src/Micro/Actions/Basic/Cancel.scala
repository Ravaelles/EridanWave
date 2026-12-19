package Micro.Actions.Basic

import Debugging.CherryVis.CherryVis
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

    // Untouchable morphs (owner order, BetaStar DT-less cancellations):
    // past twenty percent a morphing non-base keeps morphing whatever
    // the plan switched to or whatever shoots at it - the repeated
    // build/cancel ping-pong wastes the builder and the tech. Only
    // cheap (<80%) or dying (<=150 HP) bases cancel; firing completed
    // buildings keep today's fire response.
    if ( ! unit.complete && unit.unitClass.isBuilding && keepMorphing(
      unit.unitClass.isTownHall,
      progressPct(unit.remainingCompletionFrames, unit.unitClass.buildFrames),
      unit.totalHealth)) return false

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
  /**
   * Construction progress, in percent: completed share of the build.
   * Unknown totals read as nothing built, so old logic decides.
   */
  def progressPct(remainingFrames: Int, totalFrames: Int): Double =
    if (totalFrames <= 0) 0.0 else 100.0 * (totalFrames - remainingFrames) / totalFrames

  /** Past this construction progress a morphing non-base never cancels. */
  val protectedProgressPct: Double = 20.0

  /** Below this construction progress a morphing base still cancels cheap. */
  val baseCancelProgressPct: Double = 80.0

  /** At or under this health a morphing base cancels dying, whatever its progress. */
  val baseCancelHp: Int = 150

  /**
   * Untouchable morph (pure numbers for the suite, owner order, BetaStar
   * DT-less cancellations): past twenty percent a morphing non-base
   * keeps morphing whatever the plan or the guns say - the repeated
   * build/cancel ping-pong wastes the builder and the tech while the
   * enemy never shows an answer for it. Bases cancel cheap (<80%) or
   * dying (<=150 HP); completed buildings keep today's fire response.
   */
  def keepMorphing(isTownHall: Boolean, progressPct: Double, totalHp: Int): Boolean =
    if (isTownHall) ! (progressPct < baseCancelProgressPct || totalHp <= baseCancelHp)
    else progressPct > protectedProgressPct

  /** Re-cancel guard window, in frames (owner order, Steamhammer
    * f722 churn): one executed cancel per unit inside the window
    * - the same morphing Gateway logged thousands of executions
    * while its builder restarted the warp under it. */
  val recancelGuardFrames: Int = 48

  /** Re-cancel allowed (pure frames for the suite). */
  def recancelAllowed(framesSinceLastExec: Int): Boolean =
    framesSinceLastExec >= recancelGuardFrames

  private val lastExecByUnit = new scala.collection.mutable.HashMap[Int, Int]()
  private var lastExecFrame: Int = -1

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = {
    val maximumCannonRushBuilding = With.blackboard.cannonRushMaximum() && unit.isAny(Protoss.Pylon, Protoss.PhotonCannon)
    if ( ! maximumCannonRushBuilding && With.framesSince(unit.frameDiscovered) < Seconds(5)()) return false

    // Untouchable morphs (owner order, BetaStar DT-less cancellations):
    // past twenty percent a morphing non-base keeps morphing whatever
    // the plan switched to or whatever shoots at it. Only cheap (<80%)
    // or dying (<=150 HP) bases cancel; firing completed buildings keep
    // today's fire response.
    if ( ! unit.complete && unit.unitClass.isBuilding && keepMorphing(
      unit.unitClass.isTownHall,
      progressPct(unit.remainingCompletionFrames, unit.unitClass.buildFrames),
      unit.totalHealth)) return false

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
    // Re-cancel guard (owner order, Steamhammer f722 churn): one
    // execution per unit inside the window - the frame is still
    // claimed (the order already spent), nothing re-issues.
    if (With.frame < lastExecFrame) { lastExecByUnit.clear(); lastExecFrame = With.frame }
    lastExecFrame = With.frame
    if ( ! recancelAllowed(With.frame - lastExecByUnit.getOrElse(unit.id, -100000)))
      return UnitControl.Claimed

    lastExecByUnit(unit.id) = With.frame

    // Every executed cancel lands in the CherryVis logs tab with
    // what was cancelled and the bank behind it (owner order) -
    // the intent seam logs orders, this seam logs executions.
    val what =
      if ( ! unit.complete && unit.isAny(_.unitClass.isBuilding)) unit.unitClass.toString
      else if (unit.trainee.isDefined) "trainee " + unit.trainee.get.unitClass.toString
      else if (unit.upgradeProducing.isDefined) "upgrade " + unit.upgradeProducing.get.toString
      else if (unit.techProducing.isDefined) "tech " + unit.techProducing.get.toString
      else unit.unitClass.toString
    CherryVis.log(f"CANCELLED $what unit=${unit.unitClass}#${unit.id} at ${With.frame} banked=${With.self.minerals.toInt}")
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

