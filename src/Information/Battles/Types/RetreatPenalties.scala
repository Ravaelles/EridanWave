package Information.Battles.Types

import Lifecycle.With
import Mathematics.Points.Pixel

/**
 * Retreat penalties, one home (owner order 2026-12-24): every
 * matchup-specific give-up applied to the fight evaluation that
 * decides retreat vs stand lives here as a multiplier on the
 * fight evaluation (1.0 = no penalty). JudgmentModifiers turns
 * the product into a retreat-bar scale (1/factor on positive
 * bars); additive judgment modifiers (choke, caught, hysteresis)
 * keep their own list there - this class owns the multiplicative
 * matchup penalties, per race, composed by calculate().
 */
object RetreatPenalties {

  /** PvP early-far give-up fraction (owner order 2026-12-24). */
  val pvpEarlyFarPenalty: Double = 0.15

  /** PvP early-far combat-unit ceiling (strictly below). */
  val pvpEarlyMaxCombatUnits: Int = 10

  /** PvP early-far distance floor from our main, in ground tiles. */
  val pvpFarFromMainTiles: Double = 40.0

  /** PvP kernel (pure numbers for the suite): fewer than ten combat
    * units at least forty ground tiles from main, the fight
    * evaluation gives up fifteen percent - a pair trading potshots
    * against enemy dragoons far from home (MadMixT trace
    * f5259-6257) should simply leave instead of flicker-fighting. */
  def pvp(combatUnits: Int, distToMainTiles: Double): Double =
    if (combatUnits < pvpEarlyMaxCombatUnits && distToMainTiles >= pvpFarFromMainTiles) 1.0 - pvpEarlyFarPenalty
    else 1.0

  /** PvP forced-withdraw strength ceiling, in ArmyStrengthUnits
    * (owner order 2026-12-24). */
  val pvpFarWithdrawMaxArmyStrengthUnits: Double = 110.0

  /** PvP forced-withdraw kernel (pure numbers for the suite): a
    * weak army (ASU at most 110) at least forty ground tiles from
    * main does not trade - it withdraws. Stronger than the
    * early-far penalty above: a gate, not a discount. */
  def pvpFarWithdrawApplies(enemyIsProtoss: Boolean, armyStrengthUnits: Double, distToMainTiles: Double): Boolean =
    enemyIsProtoss && armyStrengthUnits <= pvpFarWithdrawMaxArmyStrengthUnits &&
      distToMainTiles >= pvpFarFromMainTiles

  /** Far-withdraw absolute block floor, in display
    * ArmyStrengthUnits (owner order 2026-12-31). */
  val pvpFarWithdrawBlockMinArmyStrengthUnits: Double = 400.0

  /** Far-withdraw absolute block army floor, in combat units. */
  val pvpFarWithdrawBlockMinCombatUnits: Int = 20

  /** Far-withdraw block kernel (pure numbers for the suite):
    * at board ASU 400+ with twenty combat units the withdraw
    * NEVER fires - the reliable read collapses to even-100
    * exactly when a crushed foe goes dark (score floor), while
    * the peak-aware board read still shows the crush. Display
    * vintage is deliberate here (owner-watched number); the
    * combat floor keeps it a midgame+ state. */
  def pvpFarWithdrawBlockedApplies(displayArmyStrengthUnits: Double, combatUnits: Int, peakFoeUnits: Double): Boolean =
    displayArmyStrengthUnits >= pvpFarWithdrawBlockMinArmyStrengthUnits &&
      combatUnits >= pvpFarWithdrawBlockMinCombatUnits &&
      peakFoeUnits >= Information.Battles.ArmyStrength.reliableFoeSkim

  /** Forced-withdraw seam for a ground centroid (posture board):
    * PvP, live army strength, ground distance to our main heart. */
  def farWithdrawLive(centroid: Pixel): Boolean =
    // Total main read (review fix): ourMain throws on baseless maps
    // (the posture board is CherryVis-gated, so impact was skipped
    // board rows there - cheap to total-ize like its siblings).
    // Board mirrors the decide gate (owner order 2026-12-31).
    ! pvpFarWithdrawBlockedApplies(
        Information.Battles.Army.strengthUnits,
        With.units.ours.view.count(u => u.alive && u.unitClass.isWarrior),
        Information.Battles.Army.rememberedPeakFoeUnits) &&
      With.geography.mainBaseOrBuilding.exists(main =>
        pvpFarWithdrawApplies(
          enemyIsProtoss = With.enemies.exists(_.isProtoss),
          armyStrengthUnits = Information.Battles.Army.strengthUnitsReliable,
          distToMainTiles = centroid.tile.groundTiles(main.heart.center).toDouble))

  /** All retreat penalties composed (pure flags for the suite):
    * the fight-evaluation multiplier after every matchup penalty.
    * PvZ/PvT penalties land here when a measured case earns one -
    * until then no race flags are carried (review fix A4: dead
    * parameters at a public seam invite callers to trust a race
    * split that is not there). */
  def calculate(enemyIsProtoss: Boolean,
                combatUnits: Int, distToMainTiles: Double): Double =
    if (enemyIsProtoss) pvp(combatUnits, distToMainTiles) else 1.0
}
