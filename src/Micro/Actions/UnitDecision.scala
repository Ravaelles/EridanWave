package Micro.Actions

/**
 * Typed dispatch decision (owner order): the closed vocabulary
 * of what a claimed frame decided. Kernels already answer in
 * sealed verdicts (KiteVerdict, ChargeStep, DuelVerdict...);
 * this type is the seam vocabulary legs map onto when they
 * issue the order, so every writer of a decision greps to its
 * case (`scripts/decision-audit.py`) and a second writer of
 * the same decision is findable instead of plausible. String
 * act() labels remain on unmigrated legs - the audit counts
 * them as migration debt. Keys feed the behavior chain, so
 * they stay stable across renames of the cases themselves.
 */
sealed trait UnitDecision { def key: String }

object UnitDecision {

  case object Survive extends UnitDecision { val key: String = "Survive" }

  case object Retreat extends UnitDecision { val key: String = "Retreat" }

  case object Rally extends UnitDecision { val key: String = "Rally" }

  case object Rejoin extends UnitDecision { val key: String = "Rejoin" }

  case object Shoot extends UnitDecision { val key: String = "Shoot" }

  case object HoldFire extends UnitDecision { val key: String = "HoldFire" }

  case object KiteAway extends UnitDecision { val key: String = "KiteAway" }

  case object Attack extends UnitDecision { val key: String = "Attack" }

  case object Push extends UnitDecision { val key: String = "Push" }

  case object Dress extends UnitDecision { val key: String = "Dress" }

  case object March extends UnitDecision { val key: String = "March" }
}
