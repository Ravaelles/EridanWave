package Gameplans.Protoss.PvZ.policy

/**
 * Stalled-surge expansion (pure numbers, owner order): a strong army
 * that cannot break a fortified Zerg base outgrows it instead of
 * grinding into it. Past two hundred skim units and fifteen warriors
 * with the global edge at or below parity-plus-fifteen against two or
 * more Sunken Colonies, the line takes the third - then the fourth -
 * and holds the middle instead of donating into masonry. The weak hand
 * below owns small armies (PvZWeakExpand); this owns the strong hand
 * that still cannot break. One base at a time: a morphing town hall
 * stands the rule down until it completes.
 */
object PvZStallExpand {

  /** Past this army skim the stalled line outgrows instead of grinding. */
  val stallArmyUnits: Double = 200.0

  /** Past this many warriors the line counts as strong, whatever the edge. */
  val stallWarriors: Int = 15

  /** At or under this global score the defense counts as unbroken. */
  val stallAdvantage: Double = 115.0

  /** At least this many Sunken Colonies make the defense a fortification. */
  val stallSunkens: Int = 2

  /** From this many mining bases the stalled line grows (the natural stands). */
  val stallMinBases: Int = 2

  /** Up to this many mining bases the stalled line keeps growing. */
  val stallMaxBases: Int = 3

  /**
   * Expand instead of grinding (pure numbers for the suite): Protoss
   * vs Zerg, two or three mining bases, a strong army, no commanding
   * edge, a fortified enemy, nothing morphing - take the next base.
   * Earlier bases belong to the reactive veto, later ones to the macro
   * game; this owns the third and the fourth alone.
   */
  def shouldExpand(
    vsZerg: Boolean,
    miningBases: Int,
    armyUnits: Double,
    warriors: Int,
    advantageScore: Double,
    sunkens: Int,
    baseMorphing: Boolean): Boolean =
    vsZerg && ! baseMorphing &&
      miningBases >= stallMinBases && miningBases <= stallMaxBases &&
      armyUnits >= stallArmyUnits && warriors > stallWarriors &&
      advantageScore <= stallAdvantage && sunkens >= stallSunkens
}
