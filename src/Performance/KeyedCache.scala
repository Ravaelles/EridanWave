package Performance

import Lifecycle.With

class KeyedCache[TValue, TKey](getValue: () => TValue, getKey: () => TKey, refreshPeriod: Int = 1) {
  // Same lock-free contract as Cache (review fix 2026-12-29):
  // volatile fields, stamp publishes first (anti-recursion),
  // value before key so a visible new key implies its value;
  // readers null-guard and compute inline instead of serving a
  // slipped null; invalidate moves only the stamp.
  @volatile private var nextUpdateFrame : Int     = 0
  @volatile private var lastKey         : TKey    = _
  @volatile private var lastValue       : TValue  = _

  @inline final def apply(): TValue = {
    if (With.frame >= nextUpdateFrame || getKey() != lastKey) {
      nextUpdateFrame = With.frame + refreshPeriod
      val value = getValue()
      lastValue = value
      lastKey = getKey()
      value
    } else {
      val value = lastValue
      if (value != null) value else getValue()
    }
  }

  @inline final def invalidate(): Unit = {
    nextUpdateFrame = With.frame
  }

  override def toString: String = String.valueOf(apply())
}
