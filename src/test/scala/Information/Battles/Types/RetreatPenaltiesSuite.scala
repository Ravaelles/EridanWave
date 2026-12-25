package Information.Battles.Types

import org.scalatest.funsuite.AnyFunSuite

class RetreatPenaltiesSuite extends AnyFunSuite {

  test("PvP early and far from main: the fight evaluation gives up fifteen percent") {
    // Owner order 2026-12-24: in PvP with fewer than 10 combat
    // units at least 40 ground tiles from our main, the retreat
    // evaluation takes a -15% penalty - a zealot+dragoon pair
    // trading potshots against two enemy dragoons far from home
    // (MadMixT trace f5259-6257: DuelCommit/Engage flicker
    // against judgment retreats) should simply leave.
    assert(RetreatPenalties.pvpEarlyFarPenalty == 0.15)
    assert(RetreatPenalties.pvp(combatUnits = 2, distToMainTiles = 40.0) == 0.85)
    assert(RetreatPenalties.pvp(combatUnits = 9, distToMainTiles = 80.0) == 0.85)
    assert(RetreatPenalties.pvp(combatUnits = 10, distToMainTiles = 40.0) == 1.0)
    assert(RetreatPenalties.pvp(combatUnits = 2, distToMainTiles = 39.9) == 1.0)
    assert(RetreatPenalties.pvp(combatUnits = 0, distToMainTiles = 100.0) == 0.85)
  }

  test("calculate routes by matchup and multiplies the penalties") {
    // PvP only: the early-far penalty never leaks into other races.
    assert(RetreatPenalties.calculate(enemyIsProtoss = true, enemyIsZerg = false, enemyIsTerran = false,
      combatUnits = 2, distToMainTiles = 60.0) == 0.85)
    assert(RetreatPenalties.calculate(enemyIsProtoss = false, enemyIsZerg = true, enemyIsTerran = false,
      combatUnits = 2, distToMainTiles = 60.0) == 1.0)
    assert(RetreatPenalties.calculate(enemyIsProtoss = false, enemyIsZerg = false, enemyIsTerran = true,
      combatUnits = 2, distToMainTiles = 60.0) == 1.0)
    assert(RetreatPenalties.calculate(enemyIsProtoss = false, enemyIsZerg = false, enemyIsTerran = false,
      combatUnits = 2, distToMainTiles = 60.0) == 1.0)
    // future per-race penalties compose multiplicatively
    // PvZ/PvT compose to no penalty today (calculate reads race flags)
    assert(RetreatPenalties.calculate(enemyIsProtoss = false, enemyIsZerg = true, enemyIsTerran = false,
      combatUnits = 2, distToMainTiles = 60.0) == 1.0)
    assert(RetreatPenalties.calculate(enemyIsProtoss = false, enemyIsZerg = false, enemyIsTerran = true,
      combatUnits = 2, distToMainTiles = 60.0) == 1.0)
  }

  test("PvP at ASU at most 110 beyond forty tiles from main is forced withdraw") {
    // Owner order 2026-12-24 (Stardust trace: ASU 99/77 with posture
    // Regroup, then Fight at ASU 31 - the army died in dribs far
    // from home): the forced-withdraw gate reads the army-wide
    // strength, not the unit count of the early-far penalty.
    assert(RetreatPenalties.pvpFarWithdrawMaxArmyStrengthUnits == 110.0)
    assert(RetreatPenalties.pvpFarWithdrawApplies(enemyIsProtoss = true, armyStrengthUnits = 110.0, distToMainTiles = 40.0))
    assert(RetreatPenalties.pvpFarWithdrawApplies(enemyIsProtoss = true, armyStrengthUnits = 70.0, distToMainTiles = 80.0))
    assert( ! RetreatPenalties.pvpFarWithdrawApplies(enemyIsProtoss = true, armyStrengthUnits = 110.1, distToMainTiles = 40.0))
    assert( ! RetreatPenalties.pvpFarWithdrawApplies(enemyIsProtoss = true, armyStrengthUnits = 70.0, distToMainTiles = 39.9))
    assert( ! RetreatPenalties.pvpFarWithdrawApplies(enemyIsProtoss = false, armyStrengthUnits = 70.0, distToMainTiles = 80.0))
  }
}
