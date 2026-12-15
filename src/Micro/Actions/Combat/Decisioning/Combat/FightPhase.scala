package Micro.Actions.Combat.Decisioning.Combat

/**
 * Fight phase (owner order, rule 11): one vocabulary for what the
 * frame is for. The order table lives in FightFlow, the priority in
 * FightPhaseKernel, the per-frame reads in FightFlow.read - this file
 * only names the seven live phases so the three never disagree
 * about them. F7: CrucialShoot and Search are gone - CrucialShoot had
 * no group in the table and its evidence field was hard-false in
 * production (the work lives in TopPriorityStage), and Search had no
 * group either (WalkStage does the hunt/search work). Dead vocabulary
 * in a safety pre-gate is worse than absent vocabulary: re-adding a
 * phase means wiring its group, its kernel row and its family in one
 * change, or the suite below does not let it in.
 */
sealed trait FightPhase { def key: String }

object FightPhase {

  case object Dodge extends FightPhase { val key: String = "Dodge" }

  case object Retreat extends FightPhase { val key: String = "Retreat" }

  case object Shoot extends FightPhase { val key: String = "Shoot" }

  case object Kite extends FightPhase { val key: String = "Kite" }

  case object Dress extends FightPhase { val key: String = "Dress" }

  case object Close extends FightPhase { val key: String = "Close" }

  case object Joining extends FightPhase { val key: String = "Joining" }

  case object March extends FightPhase { val key: String = "March" }
}
