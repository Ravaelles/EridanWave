package Information.Battles

/**
 * Pure global army strength (no game access): 100 means even, higher
 * means stronger. The gate vintage (score) reads an unscouted enemy
 * as even; the display vintage (scoreWithPeak) reads unseen as
 * 999/0 (owner order 2026-12-26). Displayed on the CherryVis board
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

  /** Infinity marker (owner order 2026-12-23): an unscouted foe
    * reads as this instead of even, so weakness gates never
    * latch on an army they have not seen. */
  val infinityScore: Double = 9876.0

  def score(ours: Double, foe: Double): Double =
    if (foe < reliableFoeSkim) 100.0
    else math.min(100.0 * ours / foe, maximumScore)

  /** Unseen-foe display score (owner order 2026-12-26, BetaStar
    * f14168: ArmyStrength cliffed 903 -> 100 in one tick while our
    * skim sat at ~18 and supply at 98): when no reliable foe was
    * ever seen (or the remembered peak decayed under the floor),
    * an army on the field reads 999 - we outmatch everything we
    * cannot see - and no army reads 0. Never even-by-default. */
  val unseenFoeScore: Double = 999.0

  /** Peak-aware score (pure numbers for the suite, owner order
    * 2026-12-26: board values pinned at 100 while drastically
    * stronger): when the foe skim collapses below the reliability
    * floor AFTER a reliable army was seen (peakFoe at/above the
    * floor), the army is gone or dark - score against the floor
    * itself instead of reading even. No reliable sighting at all
    * (or a fully decayed peak): unseenFoeScore when we field at
    * least a reliable skim's worth, else 0 - the old else-100
    * branch cliffed the display the frame the decayed peak
    * crossed the floor (BetaStar f14168 trace). Display/trend
    * reads only; strengthGATES at the seam keep the floored
    * reliable read (Army.strength*Reliable, score() above) so an
    * unseen army can never fake overwhelming. */
  def scoreWithPeak(ours: Double, foe: Double, peakFoe: Double): Double =
    if (foe >= reliableFoeSkim) score(ours, foe)
    else if (peakFoe >= reliableFoeSkim) score(ours, reliableFoeSkim)
    else if (ours >= reliableFoeSkim) unseenFoeScore
    else 0.0

  /** Peak decay (pure numbers for the suite, review fix
    * 2026-12-26): the remembered foe skim halves every
    * `halfLifeFrames` (default ten seconds), so a dark army stops
    * pinning the display at the ceiling within a couple of
    * minutes instead of forever. */
  def decayedPeak(peak: Double, framesSincePeak: Int, halfLifeFrames: Int = 240): Double =
    peak * math.pow(0.5, math.max(0, framesSincePeak).toDouble / math.max(1, halfLifeFrames))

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
