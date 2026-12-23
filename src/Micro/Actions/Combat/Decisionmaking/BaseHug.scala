package Micro.Actions.Combat.Decisionmaking

import Information.Battles.Army
import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Base-anchor decider (owner order 2026-12-23, corrected same day):
 * with fewer than seven combat units and mobile strength at or
 * below 110, the army holds within five tiles of the main base -
 * where its workers and production are - instead of walking out
 * to the main choke undersized and getting ground down there.
 * Graded by strength: as the army grows past either line the hug
 * lifts and forward posts open again. Exception: while any of
 * our buildings is under attack the hug lifts entirely - then we
 * go defend the buildings. Two readers obey this one verdict:
 * SquadAutomation terminus (no advance - return point instead)
 * and FightOrFlee (no fights while far from the anchor). Macro
 * games only: duel maps have no base texture to hold.
 */
object BaseHug {

  /** Combat-unit ceiling for the hug. */
  val maxCombatUnits: Int = 7

  /** ASU at/below which a small army hugs the base. */
  val maxArmyStrengthUnits: Double = 110.0

  /** Stay-within radius around the main base anchor, in center tiles. */
  val anchorRadiusTiles: Double = 5.0

  /** Hug predicate (pure kernel for the suite). */
  def applies(combatUnits: Int, armyStrengthUnits: Double, macroGame: Boolean): Boolean =
    macroGame && combatUnits < maxCombatUnits && armyStrengthUnits <= maxArmyStrengthUnits

  /** Far-from-anchor predicate (pure kernel for the suite). */
  def farFromAnchor(distTiles: Double): Boolean =
    distTiles > anchorRadiusTiles

  private var memoFrame: Int = Int.MinValue
  private var memoActive: Boolean = false

  /** Per-game memo reset (frame numbers restart every game). */
  def resetMemo(): Unit = {
    memoFrame = Int.MinValue
    memoActive = false
  }

  /** Live verdict, memoized inputs per frame. Lifts entirely while
    * any of our buildings is under attack (go defend them). */
  def active: Boolean = {
    if (memoFrame != With.frame) {
      memoFrame = With.frame
      memoActive = applies(
        combatUnits = With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
        armyStrengthUnits = Army.strengthUnitsOrInfinity,
        macroGame = ! With.umsMode) &&
        ! buildingsUnderAttack
    }
    memoActive
  }

  private def buildingsUnderAttack: Boolean =
    With.units.ours.view
      .filter(u => u.alive && u.unitClass.isBuilding)
      .exists(b => b.matchups.threatsInRange.nonEmpty)

  /** Distance from the main base anchor (its town hall center), in tiles. */
  def anchorDistanceTiles(unit: FriendlyUnitInfo): Double =
    unit.pixelDistanceCenter(With.geography.ourMain.heart.center) * Maff.inv32
}
