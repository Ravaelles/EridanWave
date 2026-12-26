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
 *
 * Foe inclusion (owner order 2026-12-26): the skim counts EVERY
 * tracked enemy unit - visible or fog-remembered at last-known
 * strength (UnitTracker buffer + Imagination visibility states are
 * all alive until marked Dead; Skimulator estimates hidden units
 * explicitly). Visibility at read time is NOT the filter. The only
 * exclusions are units never scouted (no information exists) and
 * units the tracker has positive evidence died (tile revisited
 * empty, building gone, warrior unseen past the 8-minute survival
 * assumption) - never a visibility check.
 */
object Army {

  // Peak foe skim seen while reliable (owner order 2026-12-26):
  // separates "army annihilated/dark after contact" (score vs the
  // floor) from "never scouted" (even 100). Single writer: the
  // Skimulator recompute (noteFoeSkim, per-frame cadence with the
  // battles that own the skim); getters here are pure reads of
  // the decayed peak (review fix: no read-updated state).
  private var peakFoeTotal: Double = 0.0
  private var peakFoeUnits: Double = 0.0
  private var peakFrame: Int = 0

  def reset(): Unit = {
    peakFoeTotal = 0.0
    peakFoeUnits = 0.0
    peakFrame = With.frame
  }

  /** Peak update from the skim recompute (Skimulator, global
    * battles): decay the stored peak to now, then max with the
    * live foe skim. */
  def noteFoeSkim(foeTotal: Double, foeUnits: Double): Unit = {
    peakFoeTotal = math.max(foeTotal, ArmyStrength.decayedPeak(peakFoeTotal, With.frame - peakFrame))
    peakFoeUnits = math.max(foeUnits, ArmyStrength.decayedPeak(peakFoeUnits, With.frame - peakFrame))
    peakFrame = With.frame
  }

  private def effectivePeakTotal: Double =
    ArmyStrength.decayedPeak(peakFoeTotal, With.frame - peakFrame)

  private def effectivePeakUnits: Double =
    ArmyStrength.decayedPeak(peakFoeUnits, With.frame - peakFrame)

  def strength: Double =
    if (With.battles == null) 100.0
    else ArmyStrength.scoreWithPeak(
      With.battles.globalAttack.us.skimStrengthTotal,
      With.battles.globalAttack.enemy.skimStrengthTotal,
      effectivePeakTotal)

  def strengthUnits: Double =
    if (With.battles == null) 100.0
    else ArmyStrength.scoreWithPeak(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits,
      effectivePeakUnits)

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
      if (foe == 0.0) ArmyStrength.infinityScore
      else ArmyStrength.score(With.battles.globalAttack.us.skimStrengthUnits, foe)
    }
}
