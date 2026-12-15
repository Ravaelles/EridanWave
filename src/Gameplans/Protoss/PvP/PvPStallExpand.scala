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
