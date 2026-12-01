package Micro.Actions.Combat.Decisioning.Combat

/**
 * Fight phase (owner order, rule 11): one vocabulary for what the
 * frame is for. The order table lives in FightFlow, the priority in
 * FightPhaseKernel, the per-frame reads in FightFlow.read - this file
 * only names the nine phases so the three never disagree about them.
 */
sealed trait FightPhase { def key: String }

object FightPhase {

  case object Dodge extends FightPhase { val key: String = "Dodge" }

  case object CrucialShoot extends FightPhase { val key: String = "CrucialShoot" }

  case object Retreat extends FightPhase { val key: String = "Retreat" }

  case object Shoot extends FightPhase { val key: String = "Shoot" }

  case object Kite extends FightPhase { val key: String = "Kite" }

  case object Dress extends FightPhase { val key: String = "Dress" }

  case object Close extends FightPhase { val key: String = "Close" }

  case object Search extends FightPhase { val key: String = "Search" }

  case object March extends FightPhase { val key: String = "March" }
}
