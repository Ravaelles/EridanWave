package Macro.Actions

/**
 * Stalled-surge expansion kernel (pure numbers, rule 11): one decision
 * for every matchup - a strong army that cannot break a fortified base
 * outgrows it instead of grinding into it. The kernel owns the shape of
 * the verdict; each matchup owns its numbers through a Profile, so a
 * tuning for one race can never move the other. Race objects
 * (PvZStallExpand, PvPStallExpand) name the fortification they read and
 * pin their own bars beside this table.
 */
object StallExpand {

  /** Per-matchup bars: what "strong but stalled" means against this foe. */
  final case class Profile(
    /** Past this army skim the stalled line outgrows instead of grinding. */
    armyUnits: Double,
    /** Past this many warriors the line counts as strong, whatever the edge. */
    warriors: Int,
    /** At or under this global score the defense counts as unbroken. */
    advantage: Double,
    /** From this many mining bases the stalled line grows. */
    minBases: Int,
    /** Up to this many mining bases the stalled line keeps growing. */
    maxBases: Int,
    /** At least this many static guns make the defense a fortification. */
    fortifications: Int)

  /**
   * Expand instead of grinding (pure numbers for the suite): the
   * matchup holds, two-to-three mining bases stand, the army is strong,
   * the edge is gone, the enemy is fortified, nothing is morphing -
   * take the next base. Earlier bases belong to the reactive vetoes,
   * later ones to the macro game; this owns the middle alone, one base
   * at a time.
   */
  def shouldExpand(
    vsFoe: Boolean,
    miningBases: Int,
    armyUnits: Double,
    warriors: Int,
    advantageScore: Double,
    staticDefense: Int,
    baseMorphing: Boolean,
    profile: Profile): Boolean =
    vsFoe && ! baseMorphing &&
      miningBases >= profile.minBases && miningBases <= profile.maxBases &&
      armyUnits >= profile.armyUnits && warriors > profile.warriors &&
      advantageScore <= profile.advantage && staticDefense >= profile.fortifications
}
