package Performance

import Lifecycle.With

class Cache[T](getValue: () => T, refreshPeriod: Int = 1) {
  // Lock-free memo (profile 2026-12-29, ZealDrag JFR: synchronized
  // apply sat atop every frame's hot paths): volatile fields, no
  // monitor. Cross-thread races are benign here by construction -
  // the bot thread and the CombatSimulation thread may both compute
  // on the same frame (wasted work, never corruption), and a reader
  // that slips between the stamp and the value write sees the
  // previous frame's memo, which every Cache consumer already
  // tolerates (values are per-frame reads with refreshPeriod >= 1).
  @volatile private var nextUpdateFrame: Int = 0
  @volatile private var lastValue: T = _
  private val defaultValue: T = lastValue

  @inline final def apply(): T = {
    val frame = With.frame
    if (frame >= nextUpdateFrame) {
      nextUpdateFrame = frame + refreshPeriod
      lastValue = getValue()
    }
    lastValue
  }

  @inline final def invalidate(): Unit = {
    nextUpdateFrame = With.frame
    lastValue = defaultValue
  }

  override def toString: String = apply().toString
}
