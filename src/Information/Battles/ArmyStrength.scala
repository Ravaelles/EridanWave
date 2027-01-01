package Information.Battles

/**
 * Pure global army strength (no game access): 100 means even, higher
 * means stronger. Both vintages compute from the REMEMBERED foe
 * army - every unit ever scouted that the tracker has not
 * evidenced dead, visible or fogged alike; a foe that leaves
 * vision keeps its last-known skim in the pool, and the
 * remembered peak covers transient collapses. A foe NEVER
 * reliably scouted reads the infinity marker when we field an
 * army (owner order 2026-12-29: the even-100 read deadlocked
 * consensus at Regroup for minutes - unseen must signal "go
 * find out", not "even"). Displayed on the CherryVis board
 * (score/units). The retreat and expo-punish kernels below are
 * suite-pinned pure rules with no production consumer yet.
 */
object ArmyStrength {

  /** Reliability floor, in skim points (owner order, BetaStar
    * f7641 ArmyStrength 899-vs-100): below roughly two
    * dragoon-equivalents of SCOUTED enemy skim the ratio is fog
    * noise (one scouted cannon read as a nine-fold advantage
    * over an unscouted army) - unknown counts as even. */
  val reliableFoeSkim: Double = 2.0

  /** Score ceiling (owner order): real ratios saturate here
    * instead of exploding to five digits against a nearly
    * unscouted enemy - every decision threshold sits below. */
  val maximumScore: Double = 1000.0

  /** Infinity marker (owner order 2026-12-23, rescaled 2026-12-29):
    * an unscouted foe reads as this instead of even, so weakness
    * gates never latch on an army they have not seen. 600 (not the
    * old 9876) keeps the trend/chart scale sane. Landmine (review
    * note 2026-12-29): 600 equals the crush-formation threshold -
    * any future DISPLAY consumer of ArmyStrengthUnits at >=600
    * fires on a never-scouted foe. Behavior gates must read the
    * reliable/OrInfinity vintages (matrix doc below); only board
    * labels may read display. */
  val infinityScore: Double = 600.0

  /** Local combat-eval pool radius, in pixels (owner order
    * 2027-01-01): fifteen euclidean tiles - straight-line
    * neighbors count whether or not a ground path or battle
    * partition admits them. */
  val localCombatEvalRadiusPx: Double = 480.0

  def score(ours: Double, foe: Double): Double =
    if (foe < reliableFoeSkim) 100.0
    else math.min(100.0 * ours / foe, maximumScore)

  /** Local combat eval (pure numbers for the suite, owner
    * order 2027-01-01): the score ratio of the two local
    * subjective pools - 1.0 at parity, 4.0 at ten dragoons
    * (2500) against five zealots (625). */
  def localCombatEval(localUs: Double, localFoe: Double): Double =
    score(localUs, localFoe) / 100.0

  /** Peak-aware score (pure numbers for the suite): when the foe
    * skim collapses below the reliability floor AFTER a reliable
    * army was seen (peakFoe at/above the floor), the army went
    * dark - score against the REMEMBERED peak size itself
    * (owner order 2026-12-28, PurpleWave trace: board cliffed
    * 255 -> 100 the moment the foe left vision). Nothing
    * reliably scouted EVER (owner order 2026-12-29, Steamhammer
    * trace: ASU pinned 100 for six minutes with a fielded army
    * and no foe scouted - the even read deadlocked consensus at
    * Regroup and the army never marched to find out): with our
    * own fielded skim the score reads infinityScore (the foe is
    * simply unseen), and 0 with nothing fielded. The peak is
    * remembered without decay once seen - a scouted army counts
    * at last-known strength until the tracker evidences death.
    * Display/trend and board-label reads only (review fix: the
    * overwhelming gate reads floored since 2026-12-29 - the
    * OrInfinity vintage serves the weakness side only, weak-PvZ
    * gate and BaseHug, where an unseen foe must not latch a
    * block; every advantage gate keeps the floored read). */
  def scoreWithPeak(ours: Double, foe: Double, peakFoe: Double): Double =
    if (foe >= reliableFoeSkim) score(ours, foe)
    else if (peakFoe >= reliableFoeSkim) score(ours, peakFoe)
    else if (ours >= reliableFoeSkim) infinityScore
    else 0.0

  /** Peak update (pure numbers for the suite, review fix): a
    * reliable live skim OVERWRITES the stored peak (last
    * reliably scouted foe size - a seen-shrunk army replaces the
    * old maximum); a dark skim below the floor holds the stored
    * peak. Max-ever conflated the floor flag with size and let a
    * long-dead army's ghost size pin dark reads forever. */
  def rememberedPeak(stored: Double, live: Double): Double =
    if (live >= reliableFoeSkim) live else stored

  /** Below this global score the attack squad breaks off, whatever the
    * local sims say: reinforcing a losing side feeds it piecemeal, and
    * fresh units march back out as the score recovers. */
  val retreatBelowStrength: Double = 130.0

  /** Duels stay sim-driven: only a real force retreats on the score. */
  val retreatMinWarriors: Int = 6

  def retreating(ours: Double, foe: Double): Boolean =
    // Reliability floor applies here too: an unscouted enemy reads even
    // (score 100), never as a retreat trigger.
    foe >= reliableFoeSkim && score(ours, foe) < retreatBelowStrength

  /**
   * Early-mirror parity floor, in percent: below this unit-count ratio
   * the attack breaks off, whatever the skim says. Skim blurs early
   * mirrors (upgrades unresearched, hulls identical), but hulls do not.
   * One floor on every map (conventions rule 31): the tolerant margin
   * tuned on baseless grinds, adopted by ladder.
   */
  val retreatBelowUnits: Double = 70.0

  /** Unit-count parity (pure numbers): the same ratio as score, but on
   * raw hulls instead of skim strength. */
  def units(oursUnits: Double, foeUnits: Double): Double =
    score(oursUnits, foeUnits)
  /**
   * Expo punish, in mobile score: a discovered Zerg expansion dies to the
   * main force once our mobile strength clearly outscales theirs. Counted
   * on units alone - a static turtle score must not fake the punch, and a
   * static-heavy defender must not hide from it either.
   */
  val expoPunishScore: Double = 140.0

  def shouldPunishExpo(isZerg: Boolean, expoKnown: Boolean, oursUnits: Double, foeUnits: Double): Boolean =
    isZerg && expoKnown && score(oursUnits, foeUnits) >= expoPunishScore

  /** Overwhelming advantage (owner order 2026-12-23): at fifteen or
    * more combat units and mobile score at least five hundred the
    * army always fights, against every race - no containment, no
    * withdrawal, close the game out. */
  val overwhelmingMinCombatUnits: Int = 15
  val overwhelmingMinArmyStrengthUnits: Double = 500.0

  def overwhelmingAdvantage(combatUnits: Int, armyStrengthUnits: Double): Boolean =
    combatUnits >= overwhelmingMinCombatUnits && armyStrengthUnits >= overwhelmingMinArmyStrengthUnits

  /** Strong advantage (owner order 2026-12-30, Steamhammer
    * trace: ASU/AS 417 on the board with posture Regroup while
    * waiting on a zealot upgrade): fifteen or more combat units
    * at mobile score three hundred plus forces Fight below the
    * overwhelming line. Seams feed the reliability-floored
    * vintage like overwhelming - the unseen sentinel never
    * reads strong. */
  val strongAdvantageMinCombatUnits: Int = 15
  val strongAdvantageMinArmyStrengthUnits: Double = 300.0

  def strongAdvantage(combatUnits: Int, armyStrengthUnits: Double): Boolean =
    combatUnits >= strongAdvantageMinCombatUnits && armyStrengthUnits >= strongAdvantageMinArmyStrengthUnits

  /** No-retreat crush lines (owner order 2026-12-29, BetaStar
    * trace: ArmyStrength 800+ yet hulls Retreated senselessly -
    * local sims at a cannon choke talked a measured crush out of
    * fights it wins by mass): at BOTH global reads seven hundred
    * plus, retreat is off entirely. Reliability vintages at the
    * seam - a measured crush only, never the unseen sentinel. */
  val noRetreatMinArmyStrength: Double = 700.0
  val noRetreatMinArmyStrengthUnits: Double = 700.0

  /** No-retreat kernel (pure numbers for the suite): both reads
    * at 700+ AND the overwhelming combat floor fielded (review
    * fix: with foe skim at the 2.0 reliability floor - one
    * scouted hull - a handful of ours trips both 700s against an
    * otherwise unscouted army; the floor keeps "never retreat"
    * reserved for measured mass, like every sibling gate). */
  def noRetreatApplies(armyStrength: Double, armyStrengthUnits: Double, combatUnits: Int): Boolean =
    armyStrength >= noRetreatMinArmyStrength && armyStrengthUnits >= noRetreatMinArmyStrengthUnits &&
      combatUnits >= overwhelmingMinCombatUnits

  /** Slow-approach lines (owner order 2026-12-29): while our
    * ArmyStrengthUnits sit at or below this line the army closes
    * distance at a third pace - a stronger-or-even foe must come
    * to our formation, not the other way round. A local
    * combatEval at/above the exception line (measured local
    * crush) waives the penalty per hull. */
  val slowApproachMaxArmyStrengthUnits: Double = 130.0
  val slowApproachMinCombatEval: Double = 7.0

  /** Slow-approach kernel (pure numbers for the suite). */
  def slowApproachApplies(armyStrengthUnits: Double, combatEval: Double): Boolean =
    armyStrengthUnits <= slowApproachMaxArmyStrengthUnits && combatEval < slowApproachMinCombatEval

  // (Slot-carpet pace scaling was measured 2026-12-29 and dropped:
  // pace/3 halved kills on 15Drag_v_16Drag - the pack arrived
  // half-dressed while the enemy closed full speed. The per-hull
  // engage routing above carries the slow-approach intent.)

  /** Crush-formation lines (owner order 2026-12-28): at display
    * ASU six hundred plus with the overwhelming combat floor
    * fielded, no formation setup and no melee leash - march
    * straight at the terminus as if formation were broken. */
  val crushFormationMinArmyStrengthUnits: Double = 600.0

  /** Crush-formation kernel (pure numbers for the suite). */
  def crushFormationApplies(armyStrengthUnits: Double, combatUnits: Int): Boolean =
    armyStrengthUnits >= crushFormationMinArmyStrengthUnits && combatUnits >= overwhelmingMinCombatUnits

  /** PvP advantage-attack lines (owner order 2026-12-28,
    * PurpleWave trace: ASU 264 with posture Regroup - the army
    * sat containing instead of pushing at 2-4x strength): in PvP
    * at mobile score above two hundred with well over twenty
    * combat units fielded, the army attacks - consensus forced,
    * attack squad staffed, posture Fight. */
  val pvpAdvantageMinArmyStrengthUnits: Double = 200.0
  val pvpAdvantageMinCombatUnits: Int = 20

  /** PvP advantage-attack kernel (pure numbers for the suite):
    * strictly above both lines (owner wording "ponad 200" /
    * "grubo ponad 20"). */
  def pvpAdvantageApplies(enemyIsProtoss: Boolean, armyStrengthUnits: Double, combatUnits: Int): Boolean =
    enemyIsProtoss && armyStrengthUnits > pvpAdvantageMinArmyStrengthUnits && combatUnits > pvpAdvantageMinCombatUnits

  /** Push-on-advantage line, in RELIABILITY-FLOORED mobile score
    * (review fix: the display vintage inflated by a tiny peak
    * could trigger PushMain with a handful of hulls - behavior
    * gates read the floored vintage like overwhelming).
    * Owner order 2026-12-28, PurpleWave trace f10651: attack
    * squad stood in Walk at its slots for 218f at ASU ~200
    * because safePushing chose ContainArmy at the last-contact
    * point - the army must push on advantage instead of
    * containing at a stale vicinity. */
  val pushAdvantageMinArmyStrengthUnits: Double = 200.0

  /** Push-on-advantage kernel (pure numbers for the suite):
    * floored score strictly above the line with at least the
    * overwhelming combat floor fielded. */
  def pushAdvantageApplies(armyStrengthUnitsFloored: Double, combatUnits: Int): Boolean =
    armyStrengthUnitsFloored > pushAdvantageMinArmyStrengthUnits && combatUnits >= overwhelmingMinCombatUnits

  /** Advantage-gate matrix (review fix - one home for the vintages):
    * overwhelming 500/15 floored (all races, consensus+board);
    * PvP advantage >200/>20 floored (PvP, consensus+staffing+board);
    * push >200/>=15 floored (all races, march target only);
    * no-retreat crush 700/700 floored + 15 combat (FightOrFlee
    * CrushHold decide, holdsGround, Combat Fallback gate);
    * static-defense tax <=135 floored (JudgmentModifiers seam);
    * slow-approach <=130 floored (Combat engage routing);
    * weak-PvZ gate <=135 OrInfinity (PvZFightGate memo);
    * forcedFight 500/20 DISPLAY (board label only, AttackPosture);
    * weakPvP <=120 DISPLAY (board label only). Behavior gates
    * read floored; labels may read display - divergence between
    * label and behavior is possible only in the dark-peak case
    * and is accepted there (label steers nothing). */

  /** PvP advantage latch band (review fix): enter strictly above
    * the attack lines, release ten ASU points or two hulls below
    * them - recruitment/consensus must not yo-yo at the boundary. */
  def pvpAdvantageFiresAndReleases(enemyIsProtoss: Boolean, armyStrengthUnits: Double, combatUnits: Int): (Boolean, Boolean) =
    (enemyIsProtoss && armyStrengthUnits > pvpAdvantageMinArmyStrengthUnits && combatUnits > pvpAdvantageMinCombatUnits,
      armyStrengthUnits <= pvpAdvantageMinArmyStrengthUnits - 10.0 || combatUnits <= pvpAdvantageMinCombatUnits - 2)

  /** DT pressure (owner order 2026-12-27): in PvP with two or
    * more Dark Templars, mobile strength at least 50, and no
    * enemy Observer tracked, force the fight unconditionally -
    * maximum early pressure while the blind window lasts. */
  val dtPressureMinDarkTemplars: Int = 2
  val dtPressureMinArmyStrengthUnits: Double = 50.0

  def dtPressureApplies(ownDarkTemplars: Int, armyStrengthUnits: Double, enemyObservers: Int,
                        enemyIsProtoss: Boolean, macroGame: Boolean): Boolean =
    macroGame && enemyIsProtoss && ownDarkTemplars >= dtPressureMinDarkTemplars &&
      armyStrengthUnits >= dtPressureMinArmyStrengthUnits && enemyObservers == 0
}
