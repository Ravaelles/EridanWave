package Gameplans.Protoss.PvZ.policy

import Macro.Actions.StallExpand

/**
 * Stalled-surge expansion vs Zerg (owner order): a strong army that
 * cannot break two Sunken Colonies outgrows them instead of grinding
 * into them. Owns the numbers, never the verdict - the shape of the
 * decision lives in StallExpand, so tuning Protoss can never move
 * Zerg. The weak hand below owns small armies (PvZWeakExpand); this
 * owns the strong hand that still cannot break.
 */
object PvZStallExpand {

  /** Zerg bars: skim, warriors, edge, bases, Sunkens. */
  val profile: StallExpand.Profile = StallExpand.Profile(
    armyUnits     = 200.0,
    warriors      = 15,
    advantage     = 115.0,
    minBases      = 2,
    maxBases      = 3,
    fortifications = 2)

  /** Expand instead of grinding (pure numbers for the suite, Zerg read): two
    * Sunken Colonies fortify the enemy; the profile owns every other bar. */
  def shouldExpand(
    vsZerg: Boolean,
    miningBases: Int,
    armyUnits: Double,
    warriors: Int,
    advantageScore: Double,
    sunkens: Int,
    baseMorphing: Boolean): Boolean =
    StallExpand.shouldExpand(vsZerg, miningBases, armyUnits, warriors, advantageScore, sunkens, baseMorphing, profile)
}
