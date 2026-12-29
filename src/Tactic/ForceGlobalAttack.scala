package Tactic

import Micro.Targeting.SunkenDiscipline
import Utilities.?

/**
 * Forced global attack behind the unseen blade (no game access): with our
 * first Dark Templar alive in a Protoss or Terran macro game and no mobile
 * detection on the enemy (Observers, Vessels), the fire support decides
 * the game now - the army marches regardless of the score instead of
 * sitting home. The only things it does not chew are covered static
 * defense without advantage; free shots stay legal so outranging guns
 * still die for nothing.
 */
object ForceGlobalAttack {

  /** Units-strength score (ArmyStrength.score, 100 = parity) that buys static objectives. */
  val staticAttackScore: Double = 140.0

  /**
   * Zerg static push, latched (owner order): covered masonry commits
   * only at +60% and rides the chew down to +10% - entering at-twice
   * flapped the line in and out of the Sunken range as the first
   * losses landed, donating the push halfway through the job. Free
   * shots stay legal through the caller, like the force above.
   */
  val zergStaticEnterScore: Double = 160.0
  val zergStaticExitScore: Double = 110.0

  /** Sunken proximity band, in tiles (owner order): inside this
    * of a live colony the whole latch band rises. One home for
    * the numbers (SunkenDiscipline) - delegation, not a copy. */
  val sunkenNearTiles: Double = SunkenDiscipline.nearTiles

  /** Sunken proximity bonus, in score points (owner order):
    * opening attempts to chew covered colonies died to ling
    * swarms for want of a real edge - near guns the push needs
    * fifty points more than the open-field bar. */
  val sunkenNearBonus: Double = SunkenDiscipline.nearBonusScore

  /** Push commits at +60% (+110% with a Sunken inside the band),
    * in the same skim score as the force bar. */
  def zergStaticEnter(score: Double, sunkenNear: Boolean = false): Boolean =
    score >= zergStaticEnterScore + (if (sunkenNear) sunkenNearBonus else 0.0)

  /** Committed push rides down to +10% (+60% near a Sunken)
    * before the line stands down. */
  def zergStaticExit(score: Double, sunkenNear: Boolean = false): Boolean =
    score <= zergStaticExitScore + (if (sunkenNear) sunkenNearBonus else 0.0)

  /**
   * Weak global score (owner order): at or below this the line sieges
   * masonry only with a crushing local edge - walking onto guns while
   * losing everywhere donates the push.
   */
  val weakGlobalScore: Double = 130.0

  /** Crushing local edge, in score: the only way to chew masonry while globally weak. */
  val crushLocalScore: Double = 200.0

  /** Globally weak at or below +30%: no commanding position anywhere. */
  def globallyWeak(globalScore: Double): Boolean =
    globalScore <= weakGlobalScore

  /** Crushing local edge at +100%: the pack outguns the guns. */
  def crushesLocal(localScore: Double): Boolean =
    localScore >= crushLocalScore

  /**
   * Static-pick advantage (pure flags for the suite, owner order):
   * globally weak lines chew masonry only with a crushing local edge -
   * otherwise the latched (or sharp) bar owns the pick. Same combiner
   * for Sunken and Cannon picks, so both filters read one verdict.
   */
  def staticAdvantaged(globalWeak: Boolean, normalAdvantaged: Boolean, localScore: Double): Boolean =
    ?(globalWeak, crushesLocal(localScore), normalAdvantaged)

  /**
   * Force the attack: macro game, Protoss or Terran enemy, our Dark
   * Templar alive, no enemy mobile detection. Pure booleans for the
   * suite; the caller reads scouting and the tracker.
   */
  def shouldForce(
    enemyIsProtoss: Boolean,
    enemyIsTerran: Boolean,
    haveDarkTemplar: Boolean,
    enemyHasDetection: Boolean,
    macroGame: Boolean): Boolean =
    macroGame && (enemyIsProtoss || enemyIsTerran) && haveDarkTemplar && ! enemyHasDetection

  /**
   * Static legality under the force (no game access): covered statics
   * wait for advantage; everything else - units, workers, bases, free
   * shots inside our own range - stays legal.
   */
  def mayHitStatic(
    forceActive: Boolean,
    targetIsStaticDefense: Boolean,
    advantaged: Boolean,
    inOurRange: Boolean): Boolean =
    ! forceActive || ! targetIsStaticDefense || advantaged || inOurRange

  /**
   * Zerg static legality (no game access): covered masonry waits for the
   * bar above, free shots stay legal - the line chews what it can
   * already hit instead of walking into a Sunken line piecemeal.
   */
  def mayHitZergStatic(vsZerg: Boolean, advantaged: Boolean, inOurRange: Boolean): Boolean =
    ! vsZerg || advantaged || inOurRange
}
