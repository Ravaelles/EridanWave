package Micro.Actions.Combat.Decisionmaking

import Information.Battles.Army
import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Latch

/**
 * Base-anchor decider (owner order 2026-12-23, corrected same day):
 * with fewer than seven combat units and mobile strength at or
 * below 110, the army holds within five tiles of the main base -
 * where its workers and production are - instead of walking out
 * to the main choke undersized and getting ground down there.
 * Latched with hysteresis (the PvZFightGate shape): inside the
 * band (seven warriors, ASU 110-120) the hug keeps its side, so
 * terminus and fight denial cannot flap across a single line as
 * warriors complete/die and ASU flickers with scouting. Exception:
 * while any of our buildings is under attack the hug lifts
 * entirely - then we go defend the buildings. Two readers obey
 * this one verdict: SquadAutomation terminus (no advance -
 * return point instead) and FightOrFlee (no fights while far
 * from the anchor). Macro games only: duel maps have no base
 * texture to hold. Race-blind by design: the read is a situation
 * (warrior count + mobile strength), not a matchup branch - the
 * same small-army discipline in every mirror.
 */
object BaseHug {

  /** Combat-unit ceiling for the hug. */
  val maxCombatUnits: Int = 7

  /** ASU at/below which a small army hugs the base. */
  val maxArmyStrengthUnits: Double = 110.0

  /** Warriors at/above which a latched hug releases. */
  val releaseCombatUnits: Int = 8

  /** ASU at/above which a latched hug releases. */
  val releaseArmyStrengthUnits: Double = 120.0

  /** Stay-within radius around the main base anchor, in center tiles. */
  val anchorRadiusTiles: Double = 5.0

  /** (fires, releases) for the shared Latch (pure kernel for the
    * suite): fires needs a small weak army in a macro game;
    * releases is growing past either line (or leaving macro).
    * Inside the band neither holds and the latch keeps its side. */
  def firesAndReleases(combatUnits: Int, armyStrengthUnits: Double, macroGame: Boolean): (Boolean, Boolean) =
    (macroGame && combatUnits < maxCombatUnits && armyStrengthUnits <= maxArmyStrengthUnits,
      ! macroGame || combatUnits >= releaseCombatUnits || armyStrengthUnits >= releaseArmyStrengthUnits)

  /** Far-from-anchor predicate (pure kernel for the suite). */
  def farFromAnchor(distTiles: Double): Boolean =
    distTiles > anchorRadiusTiles

  private val latch = new Latch
  private var memoFrame: Int = Int.MinValue
  private var memoActive: Boolean = false

  /** Per-game memo reset (the Latch itself resets via resetAll). */
  def resetMemo(): Unit = {
    memoFrame = Int.MinValue
    memoActive = false
  }

  /** Live verdict, memoized inputs per frame; the latch updates once
    * per frame on the first read. Lifts entirely while any of our
    * buildings is under attack (go defend them) - the latch state
    * keeps tracking underneath, so the hug resumes to its latched
    * side when the attack ends. */
  def active: Boolean = {
    if (memoFrame != With.frame) {
      memoFrame = With.frame
      val (fires, releases) = firesAndReleases(
        combatUnits = With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
        armyStrengthUnits = Army.strengthUnitsOrInfinity,
        macroGame = ! With.umsMode)
      memoActive = latch(0, fires, releases) && ! buildingsUnderAttack
    }
    memoActive
  }

  private def buildingsUnderAttack: Boolean =
    With.units.ours.view
      .filter(u => u.alive && u.unitClass.isBuilding)
      .exists(b => b.matchups.threatsInRange.nonEmpty)

  /** Distance from the main base anchor (its town hall center), in
    * tiles. Total (review fix): no main held reads as 0.0 - inert
    * like the sibling seams (JudgmentModifiers' no-main 0 tiles,
    * homeLastLine's false) instead of infinitely far, which would
    * deny every fight "far from" a nonexistent anchor. ourMain
    * throws on baseless maps and this seam evaluates per frame
    * next to the hug latch. */
  def anchorDistanceTiles(unit: FriendlyUnitInfo): Double =
    With.geography.mainBaseOrBuilding
      .map(main => unit.pixelDistanceCenter(main.heart.center) * Maff.inv32)
      .getOrElse(0.0)
}
