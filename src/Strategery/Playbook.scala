package Strategery

import Debugging.SimpleString
import Lifecycle.With
import Strategery.Selection.Policies._
import Strategery.Selection.Modeling._
import Strategery.Strategies.AllRaces.Sandbox
import Strategery.Strategies.Protoss.PvZGFE
import Strategery.Strategies.Strategy

class Playbook extends SimpleString {
  lazy val disabled   : Seq[Strategy]           = Seq.empty
  def policy          : StrategySelectionPolicy = StrategySelectionGreedy()
  def enemyName       : String                  = With.enemy.name
  def respectMap      : Boolean                 = policy.respectMap
  def respectHistory  : Boolean                 = policy.respectHistory
}

object StrategyGroups {
  val disabled: Vector[Strategy] = Vector[Strategy](
    Sandbox,
    PvZGFE,
  )
}

class NormalPlaybook extends Playbook {
  override lazy val disabled: Seq[Strategy] = StrategyGroups.disabled
  override def policy: StrategySelectionPolicy = StrategySelectionGreedy()
}

object TournamentPlaybook extends NormalPlaybook {
  override def policy: StrategySelectionPolicy = StrategySelectionTournament
}

object HumanPlaybook extends NormalPlaybook {
  override def policy: StrategySelectionPolicy = StrategySelectionDynamic
}

object PretrainingPlaybook extends NormalPlaybook {
  override def policy: StrategySelectionPolicy = StrategySelectionDynamic
}

class TestingPlaybook extends NormalPlaybook {
  override def policy: StrategySelectionPolicy = StrategySelectionRandom
  override def respectMap: Boolean = false
  override def respectHistory: Boolean = false
}

object DefaultPlaybook extends NormalPlaybook {
  // Merit-weighted randomization (owner order): Greedy exploited the
  // point estimate with no exploration bonus, so with thin history the
  // same opening won every noise tie-break forever - the sampler below
  // explores in proportion to merit (near-ties vary, real gaps exploit),
  // which is what randomization means on a ladder that must also win.
  override def policy: StrategySelectionPolicy = StrategySelectionDynamic
}
