package Lifecycle

/**
 * Atlantis-style own-race reads, one terse call per race:
 * `We.protoss()` instead of the five-word self check. Delegates
 * straight to the self player, so semantics never diverge from
 * `With.self` reads at call sites.
 */
object We {

  // Null-guarded: With.self is unset until onStart.
  def protoss(): Boolean = With.self != null && With.self.isProtoss

  def terran(): Boolean = With.self != null && With.self.isTerran

  def zerg(): Boolean = With.self != null && With.self.isZerg
}
