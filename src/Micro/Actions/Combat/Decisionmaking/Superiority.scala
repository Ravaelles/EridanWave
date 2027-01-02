package Micro.Actions.Combat.Decisionmaking

import Information.Battles.{Army, ArmyStrength}
import Information.Battles.Types.JudgmentModifiers
import Lifecycle.With
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Superiority verdicts (owner order 2026-12-31): THE single
 * home for "we are super strong and absolutely must not evade
 * the enemy" - what RetreatExceptions is for the retreat side,
 * this is for the formation side. Every leg that stands down
 * at crush strength reads ONE verdict here instead of
 * re-deriving crush/rich conditions at its own call site:
 *
 * - noFormations: no slot dressing, no WalkToSlot, no pack
 *   rally (melee leash included) - crush formation (reliable
 *   ASU 600+, kernel in ArmyStrength; its 600/15 line strictly
 *   subsumes the twenty-unit no-walk and 700+/35 absolute
 *   lines, which stay as standalone kernels for their other
 *   readers) or the rich-mineral ban (bank at 1000+, owner
 *   order 2027-01-01 - no slot classes at all past the line).
 *   Consumers: FormationExempt's slot verdict, Combat's walk
 *   march branch, both leashes. Never-retreat at the absolute
 *   lines rides the RetreatExceptions roster (absolute
 *   superiority + absolute no-retreat below).
 * - richArmyHold / crushHold: the never-retreat hard holds
 *   (kernels stay in JudgmentModifiers / ArmyStrength beside
 *   the strength math they harden); RetreatExceptions'
 *   holdsGround roster delegates here, and absolute
 *   superiority joins the roster beside them.
 * - overwhelmingAdvantage / strongAdvantage: forced-fight
 *   seams (kernels in ArmyStrength, memos in PvZFightGate).
 *
 * The rich ladder (three distinct rungs, do not conflating
 * them): richMineralBan (>=1000 banked minerals alone) kills
 * formations only; JudgmentModifiers.retreatScale==0
 * (>=1500 alone, or >=1000 with 150+ supply) zeroes the
 * retreat bar; richArmyHold (>=190 supply AND >=1200
 * minerals) forbids retreat outright as a hard decide.
 * Vintages ride the reliability-floored reads everywhere
 * except the rich-mineral ban (banked minerals are exact).
 * Strength math itself stays single-homed in ArmyStrength /
 * JudgmentModifiers - this object owns the verdicts + seams.
 */
object Superiority {

  /** Rich-mineral formation ban line, in banked minerals
    * (owner order 2027-01-01, was 1500+): at or past this
    * bank no formation behavior runs at all. */
  val formationBanMinMinerals: Int = 1000

  /** Rich-mineral ban kernel (pure numbers for the suite). */
  def richMineralBanApplies(minerals: Int): Boolean =
    minerals >= formationBanMinMinerals

  /** Absolute-superiority strength line, in reliability-floored
    * ArmyStrengthUnits (owner order 2026-12-31): strictly past
    * this score, with the army floor below fielded, we neither
    * dress nor retreat - the enemy is simply beaten. */
  val absoluteSuperiorityMinArmyStrengthUnits: Double = 700.0

  /** Absolute-superiority army floor, in combat units. */
  val absoluteSuperiorityMinCombatUnits: Int = 35

  /** Absolute-superiority kernel (pure numbers for the suite). */
  def absoluteSuperiorityApplies(armyStrengthUnits: Double, combatUnits: Int): Boolean =
    armyStrengthUnits > absoluteSuperiorityMinArmyStrengthUnits &&
      combatUnits >= absoluteSuperiorityMinCombatUnits

  /** Absolute no-retreat line, in DISPLAY ArmyStrengthUnits
    * (owner order 2026-12-31): at eight hundred plus the army
    * has crush measured against the foe's remembered peak -
    * past the six-hundred unseen sentinel by construction, so
    * the display vintage is safe HERE (and only here): when
    * the foe goes dark after defeat every reliability read
    * collapses to even-100 and hulls still Retreated out of
    * won games (trace f16190-16272 at board 1000). */
  val absoluteNoRetreatMinArmyStrengthUnits: Double = 800.0

  /** Dark-foe reliable ceiling (owner order 2026-12-31,
    * refined same day): reliability reads at most this when
    * the foe skim has collapsed (defeated/dark) - the won-game
    * case. Between this and the crush line the foe is
    * contesting again and normal gates own the hull. */
  val absoluteNoRetreatDarkArmyStrengthUnits: Double = 110.0

  /** Absolute no-retreat kernel (pure numbers for the suite):
    * display crush past eight hundred AND (foe dark at the
    * reliability floor OR measured reliable crush past seven
    * hundred). The display-only first cut kept hulls fighting
    * a rebuilt deathball (Iron trace: display 800+ on peak
    * memory while reliable collapsed through 300 - 223 losses
    * standing); the dark/crushed disjunction keeps the won-
    * game guarantee without the suicide tail. */
  def absoluteNoRetreatApplies(displayArmyStrengthUnits: Double, reliableArmyStrengthUnits: Double): Boolean =
    displayArmyStrengthUnits >= absoluteNoRetreatMinArmyStrengthUnits &&
      (reliableArmyStrengthUnits <= absoluteNoRetreatDarkArmyStrengthUnits ||
        reliableArmyStrengthUnits >= absoluteNoRetreatMinArmyStrengthUnits)

  /** No-formations composition kernel (pure flags for the
    * suite): any one super-strong verdict stands every
    * formation behavior down. */
  def noFormationsApplies(crushFormation: Boolean, richMineralBan: Boolean): Boolean =
    crushFormation || richMineralBan

  /** Crush-formation seam (owner order 2026-12-28): measured
    * ASU 600+ with the overwhelming combat floor - no
    * formation setup and no leash. Reliability-floored vintage
    * (the display sentinel fired undressed first contact). */
  def crushFormation: Boolean =
    ArmyStrength.crushFormationApplies(
      Army.strengthUnitsReliable, PvZFightGate.combatUnits)

  /** Rich-mineral seam: live bank against the ban line. */
  def richMineralBan: Boolean =
    richMineralBanApplies(With.self.minerals)

  /** Absolute-superiority seam: reliable ASU past the line
    * with thirty-five combat units fielded. */
  def absoluteSuperiority: Boolean =
    absoluteSuperiorityApplies(Army.strengthUnitsReliable, PvZFightGate.combatUnits)

  /** Absolute no-retreat seam: live display ASU against the
    * eight-hundred line. Rostered in RetreatExceptions'
    * holdsGround and decided in FightOrFlee beside CrushHold -
    * literally no retreat path reads past it. */
  def neverRetreat: Boolean =
    absoluteNoRetreatApplies(Army.strengthUnits, Army.strengthUnitsReliable)

  /** THE no-formations verdict: read by slot consumers
    * (FormationExempt), the walk march branch, and both
    * leashes - one place owns "too strong to dress". */
  def noFormations: Boolean =
    noFormationsApplies(crushFormation, richMineralBan)

  /** Formation-skip kernel (pure flags for the suite, owner
    * order 2027-01-02 third pass): every reason a hull may
    * skip slot dressing - crush/rich no-formations, strong
    * advantage - in ONE place. */
  def formationSkipApplies(noFormations: Boolean, strongAdvantage: Boolean): Boolean =
    noFormations || strongAdvantage

  /** Formation-skip seam: THE verdict every Combat slot gate
    * reads (walk march, both leashes, slot travel, formation
    * break). Add new skip exceptions HERE only - the ad-hoc
    * per-gate ORs drifted from each other (formation audit
    * 2027-01-02: five sites, three shapes). */
  def formationSkip: Boolean =
    formationSkipApplies(noFormations, strongAdvantage)

  /** Rich-army no-retreat seam (owner order 2026-12-25; kernel
    * in JudgmentModifiers beside the retreat scale it
    * hardens). */
  def richArmyHold(unit: FriendlyUnitInfo): Boolean =
    JudgmentModifiers.richArmyHoldApplies(
      With.self.supplyUsed200, With.self.minerals)

  /** No-retreat crush seam (owner order 2026-12-29): both
    * global reliability reads at 700+ - measured crush only
    * (ArmyStrength.noRetreatApplies kernel). */
  def crushHold(unit: FriendlyUnitInfo): Boolean =
    ArmyStrength.noRetreatApplies(
      Army.strengthReliable,
      Army.strengthUnitsReliable,
      PvZFightGate.combatUnits)

  /** Overwhelming-advantage seam (owner order 2026-12-23):
    * fifteen or more combat units at reliability-floored ASU
    * five hundred plus always fights (memos in PvZFightGate). */
  def overwhelmingAdvantage: Boolean =
    ArmyStrength.overwhelmingAdvantage(
      PvZFightGate.combatUnits, PvZFightGate.strengthUnitsFloored)

  /** Strong-advantage seam (owner order 2026-12-30): fifteen
    * plus at floored ASU 300+ forces the Fight posture below
    * the overwhelming line. */
  def strongAdvantage: Boolean =
    ArmyStrength.strongAdvantage(
      PvZFightGate.combatUnits, PvZFightGate.strengthUnitsFloored)
}
