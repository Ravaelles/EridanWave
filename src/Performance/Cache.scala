package Performance

import Lifecycle.With

class Cache[T](getValue: () => T, refreshPeriod: Int = 1) {
  // Lock-free memo (profile 2026-12-29, ZealDrag JFR: synchronized
  // apply sat atop every frame's hot paths): volatile fields, no
  // monitor. Contract (review fix 2026-12-29): the stamp publishes
  // BEFORE the value (anti-recursion: a re-entrant apply during
  // getValue sees the fresh stamp and stops). A reader slipping
  // into that window sees the previous value - or null before the
  // first compute finishes - so the reader path null-guards and
  // computes inline instead of ever serving the slipped null
  // (CacheForever's huge period made a slipped null permanent).
  // Concurrent publishers may both compute (wasted work, last
  // assignment wins); invalidate moves only the stamp, never
  // clears the value, so no interleaving can pair a fresh stamp
  // with a poisoned null. A legitimately-null getValue recomputes
  // inline on every served read inside the window (perf only).
  @volatile private var nextUpdateFrame: Int = 0
  @volatile private var lastValue: T = _

  @inline final def apply(): T = {
    val frame = With.frame
    if (frame >= nextUpdateFrame) {
      nextUpdateFrame = frame + refreshPeriod
      val value = getValue()
      lastValue = value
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
