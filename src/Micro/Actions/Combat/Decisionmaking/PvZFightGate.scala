package Micro.Actions.Combat.Decisionmaking

import Debugging.Probe
import Information.Battles.Army
import Lifecycle.With
import Utilities.Latch

/**
 * PvZ army-size advance gate (owner order 2026-12-23, refined same
 * day): in macro PvZ with fewer than seven combat units and
 * mobile-strength ratio (ArmyStrengthUnits) at or below 135, the
 * army must not advance toward the enemy - SquadAttack consults
 * this verdict to force fightConsensus off, so the terminus falls
 * back to the return point instead of the vicinity. Local fights
 * the per-hull combat forecast approves still happen where the
 * army stands (owner: walczyć można, gdy lokalny combatEval
 * pozwala; nie przesuwać się w stronę wroga). Latched with
 * hysteresis via the shared Utilities.Latch: once closed, only
 * ASU >= 145 reopens. No natural-choke routing of its own - the
 * existing return terminus is the fallback (owner call: revisit
 * only if traces show the army needs a forward hold instead).
 * Thresholds deliberately differ from ArmyStrength.retreating
 * (130 / 6, total-skim breakoff): mobile-only ratio here, and an
 * unscouted foe reads infinity (9876) so the gate never latches
 * on an unseen army. The latch is only evaluated when some hull
 * reaches the undecided estimation path (decide short-circuits):
 * an all-decided stretch can skip a release excursion entirely -
 * history loss, accepted with the call above.
 */
object PvZFightGate {

  /** Combat-unit ceiling for entering the gate. */
  val combatUnitsLimit: Int = 7

  /** ASU at/below which a small PvZ army stops seeking fights. */
  val latchEnterArmyStrengthUnits: Double = 135.0

  /** ASU at/above which a latched gate reopens. */
  val latchExitArmyStrengthUnits: Double = 145.0

  /** (fires, releases) for the shared Latch (pure kernel for the
    * suite): fires needs macro PvZ (Protoss mirror), a small army
    * and weak mobile strength; releases is ASU alone. Inside the
    * 135-145 band neither holds and the latch keeps its side. */
  def firesAndReleases(
    enemyZerg: Boolean,
    ourProtoss: Boolean,
    macroGame: Boolean,
    combatUnits: Int,
    armyStrengthUnits: Double): (Boolean, Boolean) =
    (macroGame && enemyZerg && ourProtoss && combatUnits < combatUnitsLimit && armyStrengthUnits <= latchEnterArmyStrengthUnits,
      armyStrengthUnits >= latchExitArmyStrengthUnits)

  private val latch = new Latch
  private var memoFrame: Int = Int.MinValue
  private var memoFires: Boolean = false
  private var memoReleases: Boolean = false
  private var lastVerdict: Boolean = false

  /** Per-game memo reset (the Latch itself resets via resetAll). */
  def resetMemo(): Unit = {
    memoFrame = Int.MinValue
    lastVerdict = false
  }

  /** Live verdict, memoized inputs per frame (army-wide reads are
    * O(ours)); the Latch itself resets via Latches.resetAll.
    * Transitions probe-note (key "PvZGate") for trace measurement. */
  def forbidsFight: Boolean = {
    if (memoFrame != With.frame) {
      memoFrame = With.frame
      val (fires, releases) = firesAndReleases(
        enemyZerg = With.enemies.exists(_.isZerg),
        ourProtoss = With.self.isProtoss,
        macroGame = ! With.umsMode,
        combatUnits = With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
        armyStrengthUnits = Army.strengthUnitsOrInfinity)
      memoFires = fires
      memoReleases = releases
    }
    val verdict = latch(0, memoFires, memoReleases)
    if (verdict != lastVerdict) {
      lastVerdict = verdict
      Probe.note("PvZGate", 0, s"latched=$verdict asu=${Army.strengthUnitsOrInfinity.toInt}")
    }
    verdict
  }
}
