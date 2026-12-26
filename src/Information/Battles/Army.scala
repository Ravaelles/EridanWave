package Information.Battles

import Lifecycle.With

/**
 * Global army reads (owner order, shortened from the old branch's
 * ArmyStrength board rows): 100 means even, higher means stronger.
 *
 * - `strength`: skim ratio over ALL scouted units - static defense
 *   included in both armies' totals.
 * - `strengthUnits`: skim ratio over MOBILE units only - static
 *   defense omitted from both sides, so it reads the field armies,
 *   not the turret/cannon counts behind them.
 *
 * Both read the global attack battle, the same vintage the CherryVis
 * board rows show. Pre-game (no battles yet) both read even.
 */
object Army {

  // Peak foe skim seen while reliable (owner order 2026-12-26):
  // separates "army annihilated/dark after contact" (score vs the
  // floor) from "never scouted" (even 100). Updated on read -
  // the board/trend/gate reads all pass here every frame.
  private var peakFoeTotal: Double = 0.0
  private var peakFoeUnits: Double = 0.0

  def reset(): Unit = {
    peakFoeTotal = 0.0
    peakFoeUnits = 0.0
  }

  def strength: Double =
    if (With.battles == null) 100.0
    else {
      val foe = With.battles.globalAttack.enemy.skimStrengthTotal
      peakFoeTotal = math.max(peakFoeTotal, foe)
      ArmyStrength.scoreWithPeak(
        With.battles.globalAttack.us.skimStrengthTotal, foe, peakFoeTotal)
    }

  def strengthUnits: Double =
    if (With.battles == null) 100.0
    else {
      val foe = With.battles.globalAttack.enemy.skimStrengthUnits
      peakFoeUnits = math.max(peakFoeUnits, foe)
      ArmyStrength.scoreWithPeak(
        With.battles.globalAttack.us.skimStrengthUnits, foe, peakFoeUnits)
    }

  /** Reliability-floored read (no peak memory): the gate vintage.
    * Overwhelming and far-withdraw consult this so an army that
    * went dark can never fake advantage or weakness. */
  def strengthReliable: Double =
    if (With.battles == null) 100.0
    else ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthTotal,
      With.battles.globalAttack.enemy.skimStrengthTotal)

  def strengthUnitsReliable: Double =
    if (With.battles == null) 100.0
    else ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits)

  /** Mobile-only strength with a completely unscouted foe (zero
    * skim) as infinity (9876) instead of even: weakness gates must
    * not latch on an army they have not seen at all. Partially
    * scouted foes read through score() as before. */
  def strengthUnitsOrInfinity: Double =
    if (With.battles == null) ArmyStrength.infinityScore
    else {
      val foe = With.battles.globalAttack.enemy.skimStrengthUnits
      peakFoeUnits = math.max(peakFoeUnits, foe)
      if (foe == 0.0) ArmyStrength.infinityScore
      else ArmyStrength.score(With.battles.globalAttack.us.skimStrengthUnits, foe)
    }
}
