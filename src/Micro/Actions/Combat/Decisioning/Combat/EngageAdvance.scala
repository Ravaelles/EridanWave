package Micro.Actions.Combat.Decisioning.Combat

import Tactic.Squads.Decisions.MotionVerdict

/**
 * Engage advance for postureless squads (pure modes, no game access):
 * the duel reads the latched feet-owner instead of the raw consensus,
 * so a held duel rides through the sim seesaw instead of flapping the
 * march and the duel every other frame (StandAndFire/March till death).
 * Withdraw never duels on the way out; Dress and the open march keep
 * the old consensus gate untouched.
 */
object EngageAdvance {

  def posturelessAdvance(held: MotionVerdict.Mode, fightConsensus: Boolean, marchHome: Boolean): Boolean =
    held match {
      case MotionVerdict.Duel     => ! marchHome
      case MotionVerdict.Withdraw => false
      case _                      => fightConsensus && ! marchHome
    }

  /**
   * Outlier rally yields on a held withdraw (pure mode, no game access):
   * the bus latched the feet to the retreat, so the march home owns the
   * frame - rallying to the live centroid behind its back re-aims every
   * switch and stands the hull under fire (Zeal_v_Zeal--2 f249-275:
   * Retreat/AdvanceGate flap at 50/50, 2 kills vs 10 when the same map
   * fought instead of withdrawing). Drill, duel and open-march holds
   * keep the rally untouched.
   */
  def outlierRallyStandsDown(held: MotionVerdict.Mode): Boolean =
    held == MotionVerdict.Withdraw
}
