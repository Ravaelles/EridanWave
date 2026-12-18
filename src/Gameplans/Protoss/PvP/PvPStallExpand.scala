package Gameplans.Protoss.PvP

import Macro.Actions.StallExpand

/**
 * Stalled-surge expansion vs Protoss (owner order): a strong army that
 * cannot break two Photon Cannons outgrows them instead of grinding
 * into them. Owns the numbers, never the verdict - the shape of the
 * decision lives in StallExpand, so tuning Zerg can never move the
 * mirror. Bars mirror the Zerg read until ladder says otherwise: same
 * skim, same warriors, same edge, same bases, cannons for Sunkens.
 */
object PvPStallExpand {

  /** Mirror bars: skim, warriors, edge, bases, Cannons. */
  val profile: StallExpand.Profile = StallExpand.Profile(
    armyUnits     = 200.0,
    warriors      = 15,
    advantage     = 115.0,
    minBases      = 2,
    maxBases      = 3,
    fortifications = 2)

  /** Weak-ratio bars (owner order, Steamhammer board ArmyStrength
    * 71 / ArmyStrengthUnits 502): total strength at or under
    * this score (not crushing) with mobile strength at or past
    * the mobile bar (real mobile mass) outgrows to the fourth
    * base - board quantities, both ArmyStrength.score ratios. */
  val weakMaxAdvantage: Double = 160.0
  val weakMinMobileScore: Double = 200.0
  val weakMaxBases: Int = 4

  /** Expand because the army is strong but not strong enough to
    * break defences (pure numbers for the suite, mirror read -
    * owner order): total strength at or under the weak bar (not
    * crushing) with mobile strength at or past the mobile bar
    * (real mobile mass) outgrows one base at a time from the
    * first expansion to the fourth, never while a hall morphs.
    * No fortification bar - mobile mass against an even total
    * is the whole case. The Zerg mirror owns its own copy of
    * this method and its own numbers. */
  def expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases: Int, advantageScore: Double, mobileScore: Double, baseMorphing: Boolean): Boolean =
    ! baseMorphing && miningBases >= 1 && miningBases < weakMaxBases &&
      advantageScore <= weakMaxAdvantage && mobileScore >= weakMinMobileScore

  /** Expand instead of grinding (pure numbers for the suite, mirror read):
    * two Photon Cannons fortify the enemy; the profile owns every other bar. */
  def shouldExpand(
    vsProtoss: Boolean,
    miningBases: Int,
    armyUnits: Double,
    warriors: Int,
    advantageScore: Double,
    cannons: Int,
    baseMorphing: Boolean): Boolean =
    StallExpand.shouldExpand(vsProtoss, miningBases, armyUnits, warriors, advantageScore, cannons, baseMorphing, profile)
}
