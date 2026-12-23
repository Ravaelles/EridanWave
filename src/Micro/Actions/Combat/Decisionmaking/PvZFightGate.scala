package Micro.Actions.Combat.Decisionmaking

import Information.Battles.Army
import Lifecycle.With

/**
 * PvZ army-size fight gate (owner order 2026-12-23): in macro PvZ
 * with fewer than seven combat units and mobile-strength ratio
 * (ArmyStrengthUnits) at or below 135, the army must not seek
 * fights - FightOrFlee consults this verdict and sets
 * shouldFight=false, so hulls march/regroup instead of engaging.
 * Latched with hysteresis: once closed, only ASU >= 145 reopens,
 * so the gate cannot flap around the entry threshold. Safety
 * decides in FightOrFlee (CantFlee, Static, Committed, ...) are
 * consulted first and still win over this gate.
 */
object PvZFightGate {

  /** Combat-unit ceiling for entering the gate. */
  val combatUnitsLimit: Int = 7

  /** ASU at/below which a small PvZ army stops seeking fights. */
  val latchEnterArmyStrengthUnits: Double = 135.0

  /** ASU at/above which a latched gate reopens. */
  val latchExitArmyStrengthUnits: Double = 145.0

  /** Latch transition (pure kernel for the suite): entry needs
    * macro PvZ, a small army and weak mobile strength; exit is
    * ASU alone. */
  def nextLatched(
    latchet: Boolean,
    enemyZerg: Boolean,
    macroGame: Boolean,
    combatUnits: Int,
    armyStrengthUnits: Double): Boolean =
    if (latchet) armyStrengthUnits < latchExitArmyStrengthUnits
    else macroGame && enemyZerg && combatUnits < combatUnitsLimit && armyStrengthUnits <= latchEnterArmyStrengthUnits

  private var latched: Boolean = false
  private var memoFrame: Int = Int.MinValue

  def reset(): Unit = {
    latched = false
    memoFrame = Int.MinValue
  }

  /** Live verdict, memoized per frame (army-wide reads are O(ours)). */
  def forbidsFight: Boolean = {
    if (memoFrame != With.frame) {
      memoFrame = With.frame
      latched = nextLatched(
        latchet = latched,
        enemyZerg = With.enemies.exists(_.isZerg),
        macroGame = ! With.umsMode,
        combatUnits = With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
        armyStrengthUnits = Army.strengthUnits)
    }
    latched
  }
}
