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

  def strength: Double =
    if (With.battles == null) 100.0
    else ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthTotal,
      With.battles.globalAttack.enemy.skimStrengthTotal)

  def strengthUnits: Double =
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
      if (foe == 0.0) ArmyStrength.infinityScore
      else ArmyStrength.score(With.battles.globalAttack.us.skimStrengthUnits, foe)
    }
}
