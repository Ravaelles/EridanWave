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
 * Foe inclusion (owner order 2026-12-26, expiry removed
 * 2026-12-28): the skim counts EVERY tracked enemy unit - visible
 * or fog-remembered at last-known strength (UnitTracker buffer +
 * Imagination visibility states are all alive until marked Dead;
 * Skimulator estimates hidden units explicitly). Visibility at
 * read time is NOT the filter, and neither is time unseen: a
 * warrior left in fog stays in the remembered pool indefinitely
 * (Imagination no longer pronounces warriors dead by age alone).
 * The only exclusions are units never scouted (no information
 * exists) and units the tracker has positive evidence died
 * (destroy event; buildings gone on revisit; burrowed/timed
 * clocks) - never a visibility or age check. Mobile warriors
 * have no revisited-empty death branch: they persist in the
 * pool until seen again or a destroy event removes them, which
 * inflates the remembered skim conservatively (net effect: foe
 * strength reads high-side, gates stay honest).
 */
object Army {

  // Peak foe skim seen while reliable (owner order 2026-12-26):
  // separates "army annihilated/dark after contact" (score vs the
  // floor) from "never scouted" (even 100). Single writer: the
  // Skimulator recompute (noteFoeSkim, per-frame cadence with the
  // battles that own the skim); getters here are pure reads.
  // Remembered WITHOUT decay (owner order 2026-12-28, PurpleWave
  // trace: board cliffed 255 -> 100 when the foe left vision -
  // the writer compared against the CURRENT globalAttack while
  // predict runs on the NEXT generation, so the peak stayed 0
  // forever). Magnitude IS the remembered foe size: scoreWithPeak
  // scores a dark pool against the peak itself. The live pool
  // skim remains primary (evidenced deaths shrink it); the peak
  // covers transient collapses below the reliability floor.
  private var peakFoeTotal: Double = 0.0
  private var peakFoeUnits: Double = 0.0

  def reset(): Unit = {
    peakFoeTotal = 0.0
    peakFoeUnits = 0.0
  }

  /** Peak update from the skim recompute (Skimulator, global
    * battles): last reliable skim overwrites, dark holds
    * (ArmyStrength.rememberedPeak). */
  def noteFoeSkim(foeTotal: Double, foeUnits: Double): Unit = {
    peakFoeTotal = ArmyStrength.rememberedPeak(peakFoeTotal, foeTotal)
    peakFoeUnits = ArmyStrength.rememberedPeak(peakFoeUnits, foeUnits)
  }

  /** Remembered peak foe units (measured-evidence read for
    * display-vintage gates: zero means no foe was ever
    * reliably measured - the sentinel state). */
  def rememberedPeakFoeUnits: Double = peakFoeUnits

  def strength: Double =
    if (With.battles == null) 100.0
    else ArmyStrength.scoreWithPeak(
      With.battles.globalAttack.us.skimStrengthTotal,
      With.battles.globalAttack.enemy.skimStrengthTotal,
      peakFoeTotal)

  def strengthUnits: Double =
    if (With.battles == null) 100.0
    else ArmyStrength.scoreWithPeak(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits,
      peakFoeUnits)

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
    * skim) as infinity (600) instead of even: weakness gates must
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
