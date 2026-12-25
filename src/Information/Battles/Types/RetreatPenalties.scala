package Information.Battles.Types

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

  /** PvZ kernel: no early-far penalty yet (room for matchup cases). */
  def pvz(combatUnits: Int, distToMainTiles: Double): Double = 1.0

  /** PvT kernel: no early-far penalty yet (room for matchup cases). */
  def pvt(combatUnits: Int, distToMainTiles: Double): Double = 1.0

  /** All retreat penalties composed (pure flags for the suite):
    * the fight-evaluation multiplier after every matchup penalty. */
  def calculate(enemyIsProtoss: Boolean, enemyIsZerg: Boolean, enemyIsTerran: Boolean,
                combatUnits: Int, distToMainTiles: Double): Double =
    (if (enemyIsProtoss) pvp(combatUnits, distToMainTiles) else 1.0) *
      (if (enemyIsZerg) pvz(combatUnits, distToMainTiles) else 1.0) *
      (if (enemyIsTerran) pvt(combatUnits, distToMainTiles) else 1.0)
}
