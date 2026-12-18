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

  /** Weak-ratio bars (owner order, recorded separately from the
    * mirror's copy on purpose - tune each matchup on its own
    * evidence): total strength at or under this score (not
    * crushing) with mobile strength at or past the mobile bar
    * (real mobile mass) outgrows to the fourth base. */
  val weakMaxAdvantage: Double = 160.0
  val weakMinMobileScore: Double = 200.0
  val weakMaxBases: Int = 4

  /** Expand because the army is strong but not strong enough to
    * break defences (pure numbers for the suite, Zerg read -
    * owner order): one base at a time from the first expansion
    * to the fourth, never while a hall morphs. No fortification
    * bar - mobile mass against an even total is the whole case.
    * The mirror owns its own copy of this method and its own
    * numbers; tuning one never moves the other. */
  def expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases: Int, advantageScore: Double, mobileScore: Double, baseMorphing: Boolean): Boolean =
    ! baseMorphing && miningBases >= 1 && miningBases < weakMaxBases &&
      advantageScore <= weakMaxAdvantage && mobileScore >= weakMinMobileScore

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
