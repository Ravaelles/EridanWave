package Macro.Allocation

import Lifecycle.With
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

trait Prioritized {

  private var _priority: Int = Int.MaxValue
  private var _lastPrioritizationFrame: Int = Int.MinValue

  final def isPrioritized: Boolean = {
    _lastPrioritizationFrame >= With.priorities.lastResetFrame
  }

  final def priorityUntouched: Int = {
    if (isPrioritized) _priority else Int.MaxValue
  }

  final def prioritize(): Int = {
    if (isPrioritized) _priority else {
      _lastPrioritizationFrame = With.frame
      _priority = With.priorities.nextPriority()
      _priority
    }
  }

  /** Urgent floor (owner order, BetaStar zero-cannon): emergency
    * producers stamp below every sequential priority in the
    * reset window, so the bank serves them before the pump
    * queue that starved the Forge for nine minutes. */
  final val urgentPriority: Int = -1000000

  final def prioritizeUrgent(): Int = {
    if (isPrioritized && _priority <= urgentPriority) _priority else {
      _lastPrioritizationFrame = With.frame
      _priority = urgentPriority
      _priority
    }
  }

  def units: Seq[FriendlyUnitInfo] = With.recruiter.lockedBy(this).toSeq
}
