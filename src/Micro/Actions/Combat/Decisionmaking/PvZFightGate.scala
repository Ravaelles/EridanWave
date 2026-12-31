package Micro.Actions.Combat.Decisionmaking

import Debugging.Probe
import Information.Battles.Army
import Lifecycle.With
import ProxyBwapi.Races.Protoss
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
 * army unseen at all (zero foe skim) reads infinity (600) so the
 * gate never latches before first contact. Evaluated on the
 * first fightConsensus read each frame (SquadAttack override),
 * memoized inputs - later readers share the frame's verdict.
 */
object PvZFightGate {

  /** Combat-unit ceiling for entering the gate. */
  val combatUnitsLimit: Int = 7

  /** ASU at/below which a small PvZ army stops advancing. */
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
  private var memoCombatUnits: Int = 0
  private var memoArmyStrengthUnits: Double = 100.0
  // Reliability-floored read for the overwhelming gate (review fix):
  // the OrInfinity sentinel (600 = unscouted foe) must never feed a
  // STRENGTH predicate - it exists only so weakness gates hold off.
  private var memoStrengthUnitsFloored: Double = 100.0
  private var memoDarkTemplars: Int = 0
  private var memoDragoons: Int = 0
  private var memoEnemyObservers: Int = 0
  private var memoEnemyProtoss: Boolean = false
  private var memoPvpFires: Boolean = false
  private var memoPvpReleases: Boolean = false
  private var lastVerdict: Boolean = false

  /** Per-game memo reset (the Latch itself resets via resetAll). */
  def resetMemo(): Unit = {
    memoFrame = Int.MinValue
    memoCombatUnits = 0
    memoDragoons = 0
    memoArmyStrengthUnits = 100.0
    memoStrengthUnitsFloored = 100.0
    memoPvpFires = false
    memoPvpReleases = false
    lastVerdict = false
  }

  /** Per-frame input roll shared by the gate verdict and the
    * overwhelming-advantage read (army-wide reads are O(ours)).
    * The frame stamp lands AFTER the roll (review fix): an
    * exception mid-roll must not leave a half-computed memo
    * stamped fresh for the rest of the frame. */
  private def rollMemo(): Unit = {
    if (memoFrame != With.frame) {
      memoCombatUnits = With.units.ours.count(u => u.alive && u.unitClass.isWarrior)
      memoArmyStrengthUnits = Army.strengthUnitsOrInfinity
      memoStrengthUnitsFloored = Army.strengthUnitsReliable
      memoDarkTemplars = With.units.ours.count(u => u.alive && Protoss.DarkTemplar(u))
      memoDragoons = With.units.ours.count(u => u.alive && Protoss.Dragoon(u))
      memoEnemyObservers = With.units.enemy.count(e => e.alive && e.likelyStillThere && Protoss.Observer(e))
      memoEnemyProtoss = With.enemies.exists(_.isProtoss)
      val (fires, releases) = firesAndReleases(
        enemyZerg = With.enemies.exists(_.isZerg),
        ourProtoss = With.self.isProtoss,
        macroGame = ! With.umsMode,
        combatUnits = memoCombatUnits,
        armyStrengthUnits = memoArmyStrengthUnits)
      memoFires = fires
      memoReleases = releases
      val (pvpFires, pvpReleases) = Information.Battles.ArmyStrength.pvpAdvantageFiresAndReleases(
        enemyIsProtoss = memoEnemyProtoss,
        armyStrengthUnits = memoStrengthUnitsFloored,
        combatUnits = memoCombatUnits)
      memoPvpFires = pvpFires
      memoPvpReleases = pvpReleases
      memoFrame = With.frame
    }
  }

  /** Overwhelming advantage (owner order 2026-12-23): fifteen or
    * more combat units at mobile score five hundred plus always
    * fights, against every race - SquadAttack consults this to
    * force consensus on, the posture board reads it as Fight.
    * Reads the reliability-floored vintage (review 2026-12-29:
    * the OrInfinity switch was measured on 16Drag_v_16Drag -
    * unseen-foe overwhelming marched the pack undressed into
    * first contact and spiraled to a no-fire retreat, 0 kills x4
    * games; the display sentinel alone carries the unseen signal,
    * gates march on evidence). */
  /** Reliability-floored ASU memo (Superiority seams read it;
    * the roll stays here, the verdicts live in Superiority). */
  def strengthUnitsFloored: Double = {
    rollMemo()
    memoStrengthUnitsFloored
  }

  /** Strong advantage (owner order 2026-12-30): fifteen or more
    * combat units at floored ASU 300+ forces consensus and the
    * Fight posture below the overwhelming line - a strong army
    * does not Regroup while waiting on an upgrade. */

  private val pvpLatch = new Latch

  /** PvP advantage attack (owner order 2026-12-28): ASU above
    * two hundred with well over twenty combat units in PvP -
    * SquadAttack forces consensus, Tactician staffs the attack
    * squad ahead of defense passes, the board reads Fight.
    * Reads the reliability-floored ASU like overwhelming, and
    * LATCHES (review fix): enter strictly above both lines,
    * release at ASU <= 190 or combat units <= 18 - recruitment
    * and consensus must not yo-yo at the boundary. */
  def pvpAdvantageAttack: Boolean = {
    rollMemo()
    pvpLatch(1, memoPvpFires, memoPvpReleases)
  }

  /** Live combat-unit count (memoized roll shared with the gates
    * above): the posture board's forced-Fight read pairs display
    * ASU with hulls, not supply (owner order 2026-12-27). */
  def combatUnits: Int = {
    rollMemo()
    memoCombatUnits
  }

  /** Dragoon share of combat units (memoized inputs; the
    * static-retreat composition verdict reads it). */
  def dragoonShare: Double = {
    rollMemo()
    if (memoCombatUnits <= 0) 0.0 else memoDragoons.toDouble / memoCombatUnits.toDouble
  }

  /** DT pressure (owner order 2026-12-27): PvP, 2+ own Dark
    * Templars, ASU >= 50, no enemy Observer tracked - forces
    * consensus and posture Fight unconditionally (SquadAttack +
    * TacticianBoards consult this beside overwhelmingAdvantage).
    * Reads the reliability-floored ASU like overwhelming, so a
    * dark army cannot fake the strength line. */
  def dtPressure: Boolean = {
    rollMemo()
    Information.Battles.ArmyStrength.dtPressureApplies(
      ownDarkTemplars = memoDarkTemplars,
      armyStrengthUnits = memoStrengthUnitsFloored,
      enemyObservers = memoEnemyObservers,
      enemyIsProtoss = memoEnemyProtoss,
      macroGame = ! With.umsMode)
  }

  /** Live verdict, memoized inputs per frame; the Latch itself
    * resets via Latches.resetAll. Transitions probe-note
    * (key "PvZGate") for trace measurement. */
  def forbidsFight: Boolean = {
    rollMemo()
    val verdict = latch(0, memoFires, memoReleases)
    if (verdict != lastVerdict) {
      lastVerdict = verdict
      Probe.note("PvZGate", 0, s"latched=$verdict asu=${Army.strengthUnitsOrInfinity.toInt}")
    }
    verdict
  }
}
