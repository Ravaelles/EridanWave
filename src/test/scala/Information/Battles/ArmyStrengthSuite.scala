package Information.Battles

import org.scalatest.funsuite.AnyFunSuite

class ArmyStrengthSuite extends AnyFunSuite {

  test("local combat eval pools read fifteen tiles straight-line (owner order 2027-01-01)") {
    // BetaStar trace f7306: CE:1.00 while two enemy zealots
    // stood in a straight line inside fifteen tiles - the
    // battle-partition pools excluded them (ground distance
    // past fifteen across the cliff), so localFoe read zero
    // and score() returned the even sentinel. The pools now
    // read global tracked units inside this euclidean radius.
    assert(ArmyStrength.localCombatEvalRadiusPx == 480.0)
    // The 10v5 case (BetaStar f9334: whole pack CE:1.00):
    // subjective sums are dragoon 250 vs zealot 125 - ten
    // dragoons against five zealots is a 4.0 local read, not
    // parity. Parity by value (1 dragoon vs 2 zealots) reads
    // 1.0 honestly; an empty foe pool below the skim floor
    // keeps the even sentinel by design.
    assert(ArmyStrength.localCombatEval(localUs = 2500.0, localFoe = 625.0) == 4.0)
    assert(ArmyStrength.localCombatEval(localUs = 250.0, localFoe = 250.0) == 1.0)
    assert(ArmyStrength.localCombatEval(localUs = 2500.0, localFoe = 0.0) == 1.0)
  }

  test("even strength scores a hundred") {
    assert(ArmyStrength.score(100.0, 100.0) == 100.0)
    assert(ArmyStrength.score(0.0, 0.0) == 100.0)
  }

  test("no scouted enemy counts as even") {
    assert(ArmyStrength.score(50.0, 0.0) == 100.0)
    assert(ArmyStrength.score(50.0, -10.0) == 100.0)
  }

  test("double and half scale linearly") {
    assert(ArmyStrength.score(200.0, 100.0) == 200.0)
    assert(ArmyStrength.score(50.0, 100.0) == 50.0)
  }

  test("noise-level scouted enemy counts as even, never hundreds") {
    // Owner order (BetaStar f7641: ArmyStrength 899 against one
    // scouted cannon): below roughly two dragoon-equivalents of
    // scouted enemy skim the ratio is fog noise - unknown reads
    // even, and real ratios clamp instead of exploding.
    assert(ArmyStrength.reliableFoeSkim == 2.0)
    assert(ArmyStrength.score(9.0, 1.0) == 100.0)
    assert(ArmyStrength.score(9.0, 1.99) == 100.0)
    assert(ArmyStrength.score(9.0, 2.0) == 450.0)
    assert(ArmyStrength.maximumScore == 1000.0)
    assert(ArmyStrength.score(100000.0, 2.0) == 1000.0)
  }

  test("below one-thirty the attack squad breaks off") {
    assert(ArmyStrength.retreating(ours = 124.0, foe = 100.0))
    assert(ArmyStrength.retreating(ours = 50.0, foe = 100.0))
    assert( ! ArmyStrength.retreating(ours = 130.0, foe = 100.0))
    assert( ! ArmyStrength.retreating(ours = 200.0, foe = 100.0))
    assert( ! ArmyStrength.retreating(ours = 50.0, foe = 0.0))
    // Unscouted enemy counts as even (reliability floor), never a retreat
    assert( ! ArmyStrength.retreating(ours = 50.0, foe = 1.0))
    assert(ArmyStrength.retreating(ours = 1.0, foe = 2.0))
  }

  test("a known Zerg expo dies to the main force at one-forty mobile") {
    assert(ArmyStrength.shouldPunishExpo(isZerg = true, expoKnown = true, oursUnits = 140.0, foeUnits = 100.0))
    assert(ArmyStrength.shouldPunishExpo(isZerg = true, expoKnown = true, oursUnits = 280.0, foeUnits = 100.0))
    assert( ! ArmyStrength.shouldPunishExpo(isZerg = true, expoKnown = true, oursUnits = 139.0, foeUnits = 100.0))
    assert( ! ArmyStrength.shouldPunishExpo(isZerg = true, expoKnown = false, oursUnits = 500.0, foeUnits = 100.0))
    assert( ! ArmyStrength.shouldPunishExpo(isZerg = false, expoKnown = true, oursUnits = 500.0, foeUnits = 100.0))
  }

  test("strong advantage: fifteen combat units at three hundred mobile forces the fight (owner order 2026-12-30)") {
    // Steamhammer trace: ASU/AS 417 on the board with posture
    // Regroup (waiting on a zealot upgrade) - a strong army
    // must not regroup while crushing. Below overwhelming
    // (500), this line forces consensus/posture Fight.
    assert(ArmyStrength.strongAdvantageMinCombatUnits == 15)
    assert(ArmyStrength.strongAdvantageMinArmyStrengthUnits == 300.0)
    assert(ArmyStrength.strongAdvantage(combatUnits = 15, armyStrengthUnits = 300.0))
    assert(ArmyStrength.strongAdvantage(combatUnits = 40, armyStrengthUnits = 417.0))
    assert( ! ArmyStrength.strongAdvantage(combatUnits = 15, armyStrengthUnits = 299.9))
    assert( ! ArmyStrength.strongAdvantage(combatUnits = 14, armyStrengthUnits = 1000.0))
    assert( ! ArmyStrength.strongAdvantage(combatUnits = 0, armyStrengthUnits = 0.0))
    // unscouted foe reads the reliability floor 100, never strong
    assert( ! ArmyStrength.strongAdvantage(combatUnits = 40, armyStrengthUnits = ArmyStrength.score(ours = 800.0, foe = 0.0)))
  }

  test("overwhelming advantage: fifteen combat units at five hundred mobile always fights") {
    // Owner order 2026-12-23: crush the game out at a huge lead,
    // against every race - no containment, no withdrawal.
    assert(ArmyStrength.overwhelmingMinCombatUnits == 15)
    assert(ArmyStrength.overwhelmingMinArmyStrengthUnits == 500.0)
    assert(ArmyStrength.overwhelmingAdvantage(combatUnits = 15, armyStrengthUnits = 500.0))
    assert(ArmyStrength.overwhelmingAdvantage(combatUnits = 40, armyStrengthUnits = 1000.0))
    assert( ! ArmyStrength.overwhelmingAdvantage(combatUnits = 15, armyStrengthUnits = 499.9))
    assert( ! ArmyStrength.overwhelmingAdvantage(combatUnits = 14, armyStrengthUnits = 1000.0))
    assert( ! ArmyStrength.overwhelmingAdvantage(combatUnits = 0, armyStrengthUnits = 0.0))
    // Review fix: an unscouted foe (skim 0) scores the reliability
    // floor 100 - never overwhelming, whatever our hull count. The
    // 600 infinity sentinel is a weakness-gate read only.
    val unscoutedScore = ArmyStrength.score(ours = 800.0, foe = 0.0)
    assert(unscoutedScore == 100.0)
    assert( ! ArmyStrength.overwhelmingAdvantage(combatUnits = 40, armyStrengthUnits = unscoutedScore))
  }

  test("DT pressure: two templars at ASU fifty with no enemy observer force the fight (owner order 2026-12-27)") {
    assert(ArmyStrength.dtPressureMinDarkTemplars == 2)
    assert(ArmyStrength.dtPressureMinArmyStrengthUnits == 50.0)
    def pressure(dts: Int = 2, asu: Double = 50.0, observers: Int = 0, protoss: Boolean = true, macroGame: Boolean = true) =
      ArmyStrength.dtPressureApplies(ownDarkTemplars = dts, armyStrengthUnits = asu, enemyObservers = observers,
        enemyIsProtoss = protoss, macroGame = macroGame)
    assert(pressure())
    assert(pressure(dts = 5, asu = 900.0))
    assert( ! pressure(dts = 1))
    assert( ! pressure(asu = 49.9))
    assert( ! pressure(observers = 1))
    assert( ! pressure(protoss = false))
    assert( ! pressure(macroGame = false))
  }

  test("peak-aware score: a seen-then-vanished army no longer reads even") {
    // Owner order 2026-12-26: board values pinned at 100 while
    // drastically stronger - the reliability floor read even the
    // moment the foe skim collapsed (army dead or dark).
    // Reliable foe now: plain score, peak irrelevant.
    assert(ArmyStrength.scoreWithPeak(ours = 200.0, foe = 100.0, peakFoe = 100.0) == 200.0)
    // Foe gone after a reliable sighting: scored against the
    // REMEMBERED peak size itself (owner order 2026-12-28).
    assert(ArmyStrength.scoreWithPeak(ours = 800.0, foe = 0.0, peakFoe = 50.0) == 1000.0)
    assert(ArmyStrength.scoreWithPeak(ours = 40.0, foe = 1.0, peakFoe = 50.0) == 80.0)
    assert(ArmyStrength.scoreWithPeak(ours = 4.0, foe = 0.0, peakFoe = 50.0) == 8.0)
    // Nothing reliably scouted ever (owner order 2026-12-29,
    // Steamhammer trace: ASU pinned 100 for six minutes with a
    // fielded army and no foe scouted - consensus deadlocked at
    // Regroup and the army never marched to find out): with our
    // skim at/above the floor the read is the infinity marker
    // (foe simply unseen); with nothing fielded it reads 0.
    // A reliably scouted foe that later goes dark still scores
    // against its remembered peak above - never this branch.
    assert(ArmyStrength.scoreWithPeak(ours = 800.0, foe = 0.0, peakFoe = 0.0) == ArmyStrength.infinityScore)
    assert(ArmyStrength.scoreWithPeak(ours = 800.0, foe = 1.9, peakFoe = 1.9) == ArmyStrength.infinityScore)
    assert(ArmyStrength.scoreWithPeak(ours = 2.0, foe = 0.0, peakFoe = 0.0) == ArmyStrength.infinityScore)
    assert(ArmyStrength.scoreWithPeak(ours = 1.9, foe = 0.0, peakFoe = 0.0) == 0.0)
    assert(ArmyStrength.scoreWithPeak(ours = 0.0, foe = 0.0, peakFoe = 0.0) == 0.0)
    // Reproduction pin (PurpleWave 999/cliff traces): an army
    // scouted at skim 50 that leaves vision entirely (foe skim 0)
    // reads against the remembered peak SIZE - a finite ratio
    // from the remembered pool, never the 999 sentinel, never
    // the 100 cliff, never the old floor-inflated 875.
    assert(ArmyStrength.scoreWithPeak(ours = 17.5, foe = 0.0, peakFoe = 50.0) == 35.0)
    assert(ArmyStrength.scoreWithPeak(ours = 17.5, foe = 0.0, peakFoe = 3.5) == 500.0)
    // The cliff shape from E_12:34:51: visible ratio 255 (ours
    // 63.75 vs foe 25), then foe dark - remembered peak keeps the
    // read at the same ratio family instead of snapping to 100.
    assert(ArmyStrength.scoreWithPeak(ours = 63.75, foe = 25.0, peakFoe = 25.0) == 255.0)
    assert(ArmyStrength.scoreWithPeak(ours = 63.75, foe = 0.0, peakFoe = 25.0) == 255.0)
  }

  test("push on advantage: floored ASU over 200 with 15+ combat units pushes instead of containing (owner order 2026-12-28, review fix)") {
    // Behavior gate reads the reliability-floored vintage like
    // overwhelming (the display vintage could inflate past 200
    // from a tiny remembered peak with a handful of hulls).
    assert(ArmyStrength.pushAdvantageMinArmyStrengthUnits == 200.0)
    assert(ArmyStrength.pushAdvantageApplies(armyStrengthUnitsFloored = 200.1, combatUnits = 15))
    assert(ArmyStrength.pushAdvantageApplies(armyStrengthUnitsFloored = 853.0, combatUnits = 40))
    assert( ! ArmyStrength.pushAdvantageApplies(armyStrengthUnitsFloored = 200.0, combatUnits = 40))
    assert( ! ArmyStrength.pushAdvantageApplies(armyStrengthUnitsFloored = 199.9, combatUnits = 40))
    assert( ! ArmyStrength.pushAdvantageApplies(armyStrengthUnitsFloored = 1000.0, combatUnits = 14))
    assert( ! ArmyStrength.pushAdvantageApplies(armyStrengthUnitsFloored = 100.0, combatUnits = 40))
  }

  test("remembered peak is the last reliably scouted size, held through darkness (review fix)") {
    // Sequence: seen 50 -> seen shrunk 10 -> dark. The stored
    // peak follows the reliable sightings down (not max-ever),
    // then holds through the dark stretch.
    assert(ArmyStrength.rememberedPeak(stored = 0.0, live = 50.0) == 50.0)
    assert(ArmyStrength.rememberedPeak(stored = 50.0, live = 10.0) == 10.0)
    assert(ArmyStrength.rememberedPeak(stored = 10.0, live = 0.0) == 10.0)
    assert(ArmyStrength.rememberedPeak(stored = 10.0, live = 1.9) == 10.0)
    assert(ArmyStrength.rememberedPeak(stored = 10.0, live = 2.0) == 2.0)
    assert(ArmyStrength.rememberedPeak(stored = 0.0, live = 0.0) == 0.0)
  }

  test("PvP advantage latch band: enters above both lines, releases ten points or two hulls below (review fix)") {
    def band(enemyIsProtoss: Boolean = true, asu: Double = 264.0, combatUnits: Int = 25): (Boolean, Boolean) =
      ArmyStrength.pvpAdvantageFiresAndReleases(enemyIsProtoss, asu, combatUnits)
    assert(band() == ((true, false)))
    assert(band(asu = 195.0) == ((false, false)))   // inside band: latch keeps its side
    assert(band(asu = 190.0) == ((false, true)))    // release line
    assert(band(combatUnits = 19) == ((false, false)))
    assert(band(combatUnits = 18) == ((false, true)))
    assert(band(enemyIsProtoss = false) == ((false, false)))
  }

  test("PvP advantage attack: ASU over 200 with well over twenty combat units attacks (owner order 2026-12-28)") {
    // PurpleWave trace: ASU 264-394 with AttackPosture Regroup
    // for 400-800f stretches (empty attack squad and/or consensus
    // off) - at this advantage the army pushes, PvP only.
    assert(ArmyStrength.pvpAdvantageMinArmyStrengthUnits == 200.0)
    assert(ArmyStrength.pvpAdvantageMinCombatUnits == 20)
    def adv(enemyIsProtoss: Boolean = true, asu: Double = 264.0, combatUnits: Int = 25): Boolean =
      ArmyStrength.pvpAdvantageApplies(enemyIsProtoss, asu, combatUnits)
    assert(adv())
    assert(adv(asu = 200.1, combatUnits = 21))
    assert( ! adv(asu = 200.0))
    assert( ! adv(combatUnits = 20))
    assert( ! adv(enemyIsProtoss = false))
    assert( ! adv(asu = 1000.0, combatUnits = 15))
  }

  test("no retreat at measured crush: both global reads at 700+ with the combat floor (owner order 2026-12-29)") {
    assert(ArmyStrength.noRetreatMinArmyStrength == 700.0)
    assert(ArmyStrength.noRetreatMinArmyStrengthUnits == 700.0)
    def crush(as: Double = 700.0, asu: Double = 700.0, combatUnits: Int = 15): Boolean =
      ArmyStrength.noRetreatApplies(as, asu, combatUnits)
    assert(crush())
    assert(crush(as = 987.0, asu = 800.0, combatUnits = 40))
    assert( ! crush(as = 699.9, asu = 900.0))
    assert( ! crush(as = 900.0, asu = 699.9))
    assert( ! crush(as = 100.0, asu = 100.0))
    // floor (review fix): a handful of hulls against a barely
    // scouted foe trips both 700s on skim ratios alone - that is
    // not measured mass, and never-retreat must not arm there
    assert( ! crush(combatUnits = 14))
    assert( ! crush(combatUnits = 0))
  }

  test("slow approach: ASU at most 130 closes at a third pace unless local eval crushes (owner order 2026-12-29)") {
    assert(ArmyStrength.slowApproachMaxArmyStrengthUnits == 130.0)
    assert(ArmyStrength.slowApproachMinCombatEval == 7.0)
    assert(ArmyStrength.slowApproachApplies(armyStrengthUnits = 130.0, combatEval = 1.0))
    assert(ArmyStrength.slowApproachApplies(armyStrengthUnits = 0.0, combatEval = 6.9))
    assert( ! ArmyStrength.slowApproachApplies(armyStrengthUnits = 130.1, combatEval = 1.0))
    assert( ! ArmyStrength.slowApproachApplies(armyStrengthUnits = 100.0, combatEval = 7.0))
  }

  test("crush formation: display ASU 600+ with the overwhelming combat floor breaks formation (owner order 2026-12-28)") {
    assert(ArmyStrength.crushFormationMinArmyStrengthUnits == 600.0)
    assert(ArmyStrength.crushFormationApplies(armyStrengthUnits = 600.0, combatUnits = 15))
    assert(ArmyStrength.crushFormationApplies(armyStrengthUnits = 853.0, combatUnits = 40))
    assert( ! ArmyStrength.crushFormationApplies(armyStrengthUnits = 599.9, combatUnits = 40))
    assert( ! ArmyStrength.crushFormationApplies(armyStrengthUnits = 1000.0, combatUnits = 14))
  }

  test("unit counts score like skim, with a seventy floor of their own") {
    assert(ArmyStrength.units(100.0, 100.0) == 100.0)
    assert(ArmyStrength.units(70.0, 50.0) == 140.0)
    assert(ArmyStrength.retreatBelowUnits == 70.0)
  }
}
