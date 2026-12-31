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
    // (Review fix A4: dead Zerg/Terran flags dropped from the seam.)
    assert(RetreatPenalties.calculate(enemyIsProtoss = true,
      combatUnits = 2, distToMainTiles = 60.0) == 0.85)
    assert(RetreatPenalties.calculate(enemyIsProtoss = false,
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

  test("far withdraw never fires at board ASU 400+ with twenty combat units (owner order 2026-12-31)") {
    // BetaStar trace f18444-18556: board read 1000 (foe dark
    // after defeat - reliable collapses to even-100 exactly
    // when the foe vanishes) yet PvpFarWithdraw kept firing.
    // At display ASU 400+ with a real army fielded, the
    // withdraw is absolutely off.
    def blocked(asu: Double = 400.0, combatUnits: Int = 20, peakFoeUnits: Double = 100.0): Boolean =
      RetreatPenalties.pvpFarWithdrawBlockedApplies(asu, combatUnits, peakFoeUnits)
    assert(RetreatPenalties.pvpFarWithdrawBlockMinArmyStrengthUnits == 400.0)
    assert(RetreatPenalties.pvpFarWithdrawBlockMinCombatUnits == 20)
    assert(blocked())
    assert(blocked(asu = 1000.0, combatUnits = 40))
    assert( ! blocked(asu = 399.9))
    assert( ! blocked(combatUnits = 19))
    assert( ! blocked(asu = 399.9, combatUnits = 19))
    // No measured foe peak (never scouted): the display
    // sentinel alone never blocks the withdraw.
    assert( ! blocked(asu = 600.0, peakFoeUnits = 0.0))
    assert( ! blocked(asu = 600.0, peakFoeUnits = 1.9))
    assert(blocked(asu = 600.0, peakFoeUnits = 2.0))
  }
}
