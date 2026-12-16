package Planning.ResourceLocks

import Lifecycle.With
import Macro.Allocation.Prioritized

class LockCurrency(prioritized: Prioritized) {

  var minerals            = 0
  var mineralsGranted     = 0
  var gas                 = 0
  var supply              = 0
  var satisfied           = false
  var expectedFrames      = 0
  var owner: Prioritized  = _
  
  def acquire(): Boolean = {
    owner = prioritized
    owner.prioritize()
    With.bank.request(this)
    satisfied
  }

  /** Urgent acquire (owner order): the owner stamps the urgent
    * floor before requesting, so this lock is served ahead of
    * the whole pump queue in the bank's recount. */
  def acquireUrgent(): Boolean = {
    owner = prioritized
    owner.prioritizeUrgent()
    With.bank.request(this)
    satisfied
  }
}
