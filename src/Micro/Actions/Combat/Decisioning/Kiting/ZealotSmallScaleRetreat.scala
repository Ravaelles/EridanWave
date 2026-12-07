package Micro.Actions.Combat.Decisioning.Kiting

import Lifecycle.With
import ProxyBwapi.Races.Protoss

/**
 * Small-scale retreat (owner order, 4+3Zeal): a zealot dueling two or
 * more live enemies whose guns reach it never trades the stand -
 * standing in a 1v2 donates the hull while the pack fights elsewhere.
 * The hull steps off the contact to regroup, so the line trades the
 * next grind two-on-one instead of one-on-two. Retreats are not
 * duels (rule 11): this reads the fight, never the verdict - a
 * blade whose skirmish already voted fight still yields a lost grind.
 * Pure flags in, no game reads; split beside KiteRetreat so the
 * regroup question has one home.
 */
object ZealotSmallScaleRetreat {

  /** Outnumbered grind, in live enemies whose guns reach the blade:
    * two on one is a regroup, never a trade. */
  val mobbedFoes: Int = 2

  /** Retreat cooldown, in frames (owner order): a blade this far from
    * firing steps off - a nearly ready gun spends its volley first,
    * like the loaded-gun kite gate beside it. */
  val retreatCooldownFrames: Int = 12

  /**
   * Mobbed-blade retreat (pure flags for the suite, owner order,
   * 4+3Zeal): a zealot in a Protoss grind, out of formation drill,
   * with two-plus live foes on it and a cooling gun yields the grind -
   * the line regroups instead of donating the hull. Health never
   * gates it above the drill below: a full hull in a 1v2 donates
   * just as dead as a bleeding one. Non-zealots and mirrors keep
   * today's legs - blades only, Protoss grinds only.
   */
  def shouldRetreat(
    isZealot: Boolean,
    foeProtoss: Boolean,
    mobbedFoes: Int,
    cooldownLeft: Int,
    cooldownFrames: Int = retreatCooldownFrames,
    mobbedBar: Int = mobbedFoes): Boolean =
    isZealot && foeProtoss && mobbedFoes >= mobbedBar && cooldownLeft > cooldownFrames
}
