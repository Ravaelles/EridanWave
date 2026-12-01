package Micro.Actions.Combat.Decisioning

/**
 * Fight snapshot: flat per-frame reads the phase kernel decides off.
 * Every field is a plain boolean so the kernel stays pure and the
 * priority table below pins field by field - a reorder fails in the
 * suite, never in a game. Live dispatch walks the phase table with
 * the same order while stages keep their exact gates; this kernel is
 * its specification (unit suite), the StarEngine pilot's brain, and
 * the vocabulary of the trace - never a second implementation.
 */
final case class FightSnapshot(
  canAct: Boolean,
  dodgeNeeded: Boolean,
  marchOwnsFeet: Boolean,
  crucialVictimArmed: Boolean,
  retreatOrdered: Boolean,
  loadedShot: Boolean,
  kiteWanted: Boolean,
  dressHolds: Boolean,
  closeCalled: Boolean,
  searchWanted: Boolean)
