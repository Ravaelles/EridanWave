package Micro.Actions.Combat.Decisioning.Formation

import Information.Battles.ArmyStrength

/**
 * Zealots behind goons (owner order: blades never trade into hydra
 * range alone): while no enemy melee presses any squad Dragoon, blades
 * hold two tiles behind the foremost Dragoon instead of dueling
 * hydras they cannot touch - unupgraded legs donate themselves to a
 * kiting gunline, and the line needs its flank, not a solo duel.
 * Exceptions only: blades that ARE the army (seventy percent or more
 * of the pack) and local overmatch (twice as strong in the pack
 * radius) - both fight, everything else dresses behind the guns.
 * Pure numbers for the suite; the step math is AdjustLine's own
 * (same approach: yield past tolerance, land on anchor-minus-tolerance).
 */
object ZealotsBehindGoons {

  /** Melee press band, in tiles: blades this close to any Dragoon
    * mean the pack brawls - the hold only owns the gun duel. Owner
    * order: the band is 2.8, the ling's own reach past the guns. */
  val meleePressTiles: Double = 2.8

  /** Hold line, in tiles behind the foremost Dragoon. */
  val behindTiles: Double = 2.0

  /** Blade share at or above which blades ARE the army and fight. */
  val bladeShare: Double = 0.7

  /** Local odds at or above which the pack trades instead of holding. */
  val localOdds: Double = 2.0

  /** Pack radius, in tiles: the local window, like the tank pack verdict. */
  val packRadiusTiles: Double = 12.0

  /**
   * Press-free pack (pure flags for the suite): at least one Dragoon
   * mustered, none with melee on top. An empty roster is not a free
   * pack - with no guns the leash owns the blades instead.
   */
  def pressFree(dragoonPressed: Seq[Boolean]): Boolean =
    dragoonPressed.nonEmpty && dragoonPressed.forall(pressed => ! pressed)

  /**
   * Blades are the army (pure numbers for the suite): at seventy
   * percent of the pack there is no gunline to hide behind.
   */
  def bladeMajority(blades: Int, warriors: Int): Boolean =
    warriors > 0 && blades.toDouble / warriors >= bladeShare

  /**
   * Local overmatch (pure skim for the suite): twice as strong inside
   * the pack radius trades instead of holding. No foe in the window
   * reads as even, never as won - ghosts do not promote a duel.
   */
  def outmatches(usSkim: Double, foeSkim: Double): Boolean =
    ArmyStrength.score(usSkim, foeSkim) >= 100.0 * localOdds
}
