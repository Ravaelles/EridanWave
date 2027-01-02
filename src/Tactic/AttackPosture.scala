package Tactic

import Tactic.Squads.AttackModes
import Tactic.Squads.AttackModes.AttackMode

/**
 * Attack posture decider (single decider for the posture label):
 * maps the attack squad's mode, fight consensus and engaged
 * fraction onto the Fight / Withdraw / HoldLine / Regroup
 * vocabulary published on the board. Pure kernel, no game reads -
 * the publish seam (TacticianBoards) feeds it live signals.
 *
 * Race-dependent rules enter here: the seam reads the enemy race
 * (With.enemies, as publishEnemy already does) and passes it in
 * when the first per-race branch lands; until then the kernel is
 * race-independent by design, pinned per mode/consensus/contact.
 * Note this label steers nothing by itself - mode choice lives in
 * SquadAttack.chooseMode and consensus in TFriendlyUnitGroup.
 */
object AttackPosture {

  /** Weak-PvP line (owner order 2026-12-26, supply term dropped
    * 2026-12-28): in PvP at ArmyStrengthUnits at most 120, the
    * posture is Withdraw - a weak army does not posture as
    * fighting, whatever its worker supply says. The seam feeds
    * the display ASU vintage (strengthUnits, the board number
    * the owner reads). */
  val weakPvPMaxArmyStrength: Double = 120.0

  /** Weak-PvP read (pure numbers for the suite). */
  def weakPvPApplies(enemyIsProtoss: Boolean, armyStrengthUnits: Double): Boolean =
    enemyIsProtoss && armyStrengthUnits <= weakPvPMaxArmyStrength

  /** Weak-PvZ line (owner order 2026-12-29): absolute - in PvZ at
    * ArmyStrength (the board total) at most 100, the posture is
    * Withdraw, no exceptions short of overwhelming. A Zerg army
    * we cannot out-score is not postured as fighting. */
  val weakPvZMaxArmyStrength: Double = 100.0

  /** Weak-PvZ read (pure numbers for the suite). */
  def weakPvZApplies(enemyIsZerg: Boolean, armyStrength: Double): Boolean =
    enemyIsZerg && armyStrength <= weakPvZMaxArmyStrength

  /** Forced-Fight lines (owner order 2026-12-27, BetaStar trace:
    * board showed ArmyStrengthUnits 999 with posture Withdraw -
    * the reliability-vintage far-withdraw read disagrees with the
    * display skim): at display ASU >= 500 with at least 20 combat
    * units fielded, the posture is Fight unconditionally, ahead
    * of far-withdraw and weak-PvP. Label only - consensus
    * behavior keeps its reliability reads. (Supply was the first
    * calibration; combat units replaced it same day - supply
    * counts workers, hulls are what fights.) */
  val forcedFightMinArmyStrengthUnits: Double = 500.0
  val forcedFightMinCombatUnits: Int = 20

  /** Forced-Fight read (pure numbers for the suite). */
  def forcedFightApplies(armyStrengthUnits: Double, combatUnits: Int): Boolean =
    armyStrengthUnits >= forcedFightMinArmyStrengthUnits && combatUnits >= forcedFightMinCombatUnits

  /** Engaging-PvT line (owner order 2027-01-01): in PvT at
    * display ArmyStrengthUnits at/above this, the posture is
    * always Fight - label only, consensus keeps its reads. */
  val engagingPvTMinArmyStrengthUnits: Double = 140.0

  /** Engaging-PvT hull floor (review fix): display ASU reads
    * the 600 sentinel against an unscouted foe from the first
    * pair of dragoons - below this fielded army the Fight
    * label (and empty-squad unmask) means nothing. */
  val engagingPvTMinCombatUnits: Int = 10

  /** Engaging-PvT read (pure flags/numbers for the suite). */
  def engagingPvTApplies(enemyIsTerran: Boolean, armyStrengthUnits: Double, combatUnits: Int): Boolean =
    enemyIsTerran && armyStrengthUnits >= engagingPvTMinArmyStrengthUnits &&
      combatUnits >= engagingPvTMinCombatUnits

  /** Posture mapping (pure kernel for the suite): no squad at all
    * regroups, whatever the army-wide signals say (review fix - an
    * empty attack squad publishing "Fight" misled every trace read);
    * overwhelming advantage fights over every other signal once a
    * squad exists, contain included; a forced far withdraw (PvP,
    * ASU <= 110, >= 40 tiles from main - RetreatPenalties) and a
    * weak PvP army (ASU <= 120) reads Withdraw
    * even with no contact yet; ContainArmy holds the line;
    * a non-fighting squad in contact withdraws; no contact yet
    * regroups; everything else fights. */
  /** Posture publish debounce, in frames (owner order
    * 2026-12-30): a candidate posture must hold this long
    * before it publishes to the board/Logs tab - transient
    * Fight<->Withdraw flips inside the window are noise, not
    * strategic changes. */
  val postureLogDebounceFrames: Int = 240

  /** Posture publish kernel (pure flags for the suite): the
    * current read still equals the candidate tracked since
    * first sighting, for at least the debounce window. */
  def posturePublishApplies(current: String, candidate: String, candidateFrames: Int): Boolean =
    current == candidate && candidateFrames >= postureLogDebounceFrames

  /** Posture reason (pure kernel for the suite, owner order
    * 2026-12-30): WHY the posture is what it is, with the army
    * strength value that drove it - published beside every
    * posture change so a trace reader never guesses. Mirrors
    * of()'s priority exactly: empty squad, overwhelming (the
    * caller pre-formats which sub-signal fired, e.g.
    * "StrongAdvantage(ASU:417)"), far withdraw, weak PvP/PvZ
    * (EnemyTooStrong with the driving vintage's value),
    * contain, contact withdraw, no-consensus regroup, fight. */
  def reasonFor(modeEmpty: Boolean, overwhelmingReason: String, farWithdraw: Boolean, weakPvP: Boolean, weakPvZ: Boolean,
                contain: Boolean, fightConsensus: Boolean, engaged01: Double, armyStrength: Int, armyStrengthUnits: Int): String =
    if (modeEmpty) "NoAttackSquad"
    else if (overwhelmingReason.nonEmpty) overwhelmingReason
    else if (farWithdraw) s"FarWithdraw(ASU:$armyStrengthUnits)"
    else if (weakPvP) s"EnemyTooStrong(ASU:$armyStrengthUnits)"
    else if (weakPvZ) s"EnemyTooStrong(AS:$armyStrength)"
    else if (contain) "Contain"
    else if ( ! fightConsensus && engaged01 > 0.0) s"WithdrawContact(ASU:$armyStrengthUnits)"
    else if ( ! fightConsensus) s"HoldLineNoConsensus(ASU:$armyStrengthUnits)"
    else s"FightConsensus(ASU:$armyStrengthUnits)"

  // Posture vocabulary (owner order 2026-12-30): every string
  // below is defined exactly once, here, and returned only by
  // of() under its condition - boards, logs and callers compare
  // against these constants, never hand-written literals.
  val Regroup: String = "Regroup"
  val Fight: String = "Fight"
  val Withdraw: String = "Withdraw"
  val HoldLine: String = "HoldLine"

  /** Overwhelming sub-reason (pure flags for the suite, owner
    * order 2026-12-30): the FIRST firing overwhelming
    * sub-signal, formatted with the driving ASU value; empty
    * when no sub-signal fired. The seam passes its live reads;
    * of() only sees the resulting boolean via overwhelming. */
  def overwhelmingReason(dtPressure: Boolean, pvpAdvantage: Boolean, strongAdvantage: Boolean,
                         overwhelmingAdvantage: Boolean, forcedFight: Boolean, engagingPvT: Boolean = false, armyStrengthUnits: Int): String =
    if (dtPressure) s"DTPressure(ASU:$armyStrengthUnits)"
    else if (pvpAdvantage) s"PvPAdvantage(ASU:$armyStrengthUnits)"
    else if (strongAdvantage) s"StrongAdvantage(ASU:$armyStrengthUnits)"
    else if (overwhelmingAdvantage) s"Overwhelming(ASU:$armyStrengthUnits)"
    else if (forcedFight) s"ForcedFight(ASU:$armyStrengthUnits)"
    else if (engagingPvT) s"EngagingPvT(ASU:$armyStrengthUnits)"
    else ""

  /** Bot situation labels (owner order 2026-12-31): one
    * human-readable line answering "what is the bot doing
    * right now" on the board, beside AttackPosture - early
    * defense, marching, containing, razing which base,
    * retreating. Defined once here like the posture
    * vocabulary; situationOf below is the only returner. */
  val EarlyDefenseVsZerg: String = "EarlyDefenseVsZerg"
  val MarchingToEnemy: String = "MarchingToEnemy"
  val ContainingNatural: String = "ContainingNatural"
  val ContainingThirdBase: String = "ContainingThirdBase"
  val AttackingNatural: String = "AttackingNatural"
  val AttackingThirdBase: String = "AttackingThirdBase"
  val AttackingMain: String = "AttackingMain"
  val Fighting: String = "Fighting"
  val Retreating: String = "Retreating"

  /** Bot situation (pure kernel for the suite): the board's
    * one-line state read. Retreat outranks all (a withdrawing
    * army is not containing anything); early Zerg pressure at
    * home reads as the defense it is; contact names its base
    * kind - third base first, the base we historically
    * forgot while razing the natural. */
  def situationOf(posture: String, containMode: Boolean, engaged: Boolean, enemyIsZerg: Boolean, earlyGame: Boolean,
                  underAttackAtHome: Boolean, targetIsThirdBase: Boolean, targetIsNatural: Boolean, targetIsMain: Boolean): String =
    if (posture == Withdraw) Retreating
    else if (earlyGame && enemyIsZerg && underAttackAtHome) EarlyDefenseVsZerg
    else if (containMode && targetIsThirdBase) ContainingThirdBase
    else if (containMode) ContainingNatural
    else if (engaged && targetIsThirdBase) AttackingThirdBase
    else if (engaged && targetIsNatural) AttackingNatural
    else if (engaged && targetIsMain) AttackingMain
    else if (engaged) Fighting
    else if (posture == Fight) MarchingToEnemy
    else posture

  def of(mode: Option[AttackMode], fightConsensus: Boolean, engaged01: Double, overwhelming: Boolean = false, farWithdraw: Boolean = false, weakPvP: Boolean = false, weakPvZ: Boolean = false): String =
    // Vocabulary trim (owner order 2027-01-02): posture is only
    // Fight / Withdraw / HoldLine. The old "Regroup" label fired
    // from two artifacts - no attack squad at all (even at ASU
    // 263 leaving our own main, Steamhammer trace) and no
    // consensus without contact - both read as indecision on the
    // board. Overwhelming/weak/far signals now own the empty
    // case too; without a signal the strength read decides:
    // fighting consensus fights, contact without consensus
    // withdraws, silent no-consensus holds the line.
    if (overwhelming) Fight
    else if (farWithdraw) Withdraw
    else if (weakPvP) Withdraw
    else if (weakPvZ) Withdraw
    else if (mode.contains(AttackModes.ContainArmy)) HoldLine
    else if ( ! fightConsensus && engaged01 > 0.0) Withdraw
    else if ( ! fightConsensus) HoldLine
    else Fight
}
