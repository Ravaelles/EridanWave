package Information.Battles

import org.scalatest.funsuite.AnyFunSuite

class ArmyStrengthSuite extends AnyFunSuite {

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
    // 9876 infinity sentinel is a weakness-gate read only.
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
    // Foe gone after a reliable sighting: scored against the floor.
    assert(ArmyStrength.scoreWithPeak(ours = 800.0, foe = 0.0, peakFoe = 50.0) == 1000.0)
    assert(ArmyStrength.scoreWithPeak(ours = 40.0, foe = 1.0, peakFoe = 50.0) == 1000.0)
    assert(ArmyStrength.scoreWithPeak(ours = 4.0, foe = 0.0, peakFoe = 50.0) == 200.0)
    // Never scouted a reliable army (owner order 2026-12-26,
    // BetaStar f14168 cliff): fielding an army reads 999, fielding
    // nothing reads 0 - never even-by-default.
    assert(ArmyStrength.scoreWithPeak(ours = 800.0, foe = 0.0, peakFoe = 0.0) == 999.0)
    assert(ArmyStrength.scoreWithPeak(ours = 800.0, foe = 1.9, peakFoe = 1.9) == 999.0)
    assert(ArmyStrength.scoreWithPeak(ours = 2.0, foe = 0.0, peakFoe = 0.0) == 999.0)
    assert(ArmyStrength.scoreWithPeak(ours = 1.9, foe = 0.0, peakFoe = 0.0) == 0.0)
    assert(ArmyStrength.scoreWithPeak(ours = 0.0, foe = 0.0, peakFoe = 0.0) == 0.0)
    // The f14168 cliff reproduced as pure numbers: foe dark, peak
    // skim 3.5 decayed one half-life under the floor - the old
    // else-100 branch flipped 903 -> 100 in one tick; now the
    // unseen branch holds ~maximal instead.
    val decayedUnderFloor = ArmyStrength.decayedPeak(peak = 3.5, framesSincePeak = 240)
    assert(decayedUnderFloor < ArmyStrength.reliableFoeSkim)
    assert(ArmyStrength.scoreWithPeak(ours = 17.5, foe = 0.0, peakFoe = 50.0) == 875.0)
    assert(ArmyStrength.scoreWithPeak(ours = 17.5, foe = 0.0, peakFoe = decayedUnderFloor) == 999.0)
  }

  test("the remembered peak decays with a ten-second half-life") {
    // Review fix: an undecayed peak pinned the display at the
    // ceiling forever after one reliable sighting.
    assert(ArmyStrength.decayedPeak(peak = 800.0, framesSincePeak = 0) == 800.0)
    assert(math.abs(ArmyStrength.decayedPeak(peak = 800.0, framesSincePeak = 240) - 400.0) < 1e-9)
    assert(math.abs(ArmyStrength.decayedPeak(peak = 800.0, framesSincePeak = 480) - 200.0) < 1e-9)
    assert(ArmyStrength.decayedPeak(peak = 800.0, framesSincePeak = -50) == 800.0)
    assert(ArmyStrength.decayedPeak(peak = 0.0, framesSincePeak = 240) == 0.0)
  }

  test("unit counts score like skim, with a seventy floor of their own") {
    assert(ArmyStrength.units(100.0, 100.0) == 100.0)
    assert(ArmyStrength.units(70.0, 50.0) == 140.0)
    assert(ArmyStrength.retreatBelowUnits == 70.0)
  }
}
