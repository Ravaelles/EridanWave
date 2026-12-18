package Gameplans.Protoss.PvP

import org.scalatest.funsuite.AnyFunSuite

class PvPStallExpandSuite extends AnyFunSuite {

  test("a strong stalled mirror outgrows instead of grinding") {
    // Owner order: same shape as the Zerg read - past two hundred skim
    // units and fifteen warriors with the edge at or below 115 against
    // two Cannons, two or three mining bases take the next one. Bars
    // mirror Zerg until ladder says otherwise; the verdict shape is
    // shared, the numbers are not.
    assert(PvPStallExpand.profile.armyUnits == 200.0)
    assert(PvPStallExpand.profile.warriors == 15)
    assert(PvPStallExpand.profile.advantage == 115.0)
    assert(PvPStallExpand.profile.minBases == 2)
    assert(PvPStallExpand.profile.maxBases == 3)
    assert(PvPStallExpand.profile.fortifications == 2)
    assert(PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 2, armyUnits = 210.0, warriors = 18, advantageScore = 90.0, cannons = 3, baseMorphing = false))
    assert(PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 3, armyUnits = 260.0, warriors = 25, advantageScore = 100.0, cannons = 2, baseMorphing = false))
  }

  test("the weak, the winning, the unfortified and the mid-morph never trigger it") {
    assert( ! PvPStallExpand.shouldExpand(vsProtoss = false, miningBases = 2, armyUnits = 210.0, warriors = 18, advantageScore = 90.0, cannons = 3, baseMorphing = false))
    assert( ! PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 1, armyUnits = 210.0, warriors = 18, advantageScore = 90.0, cannons = 3, baseMorphing = false))
    assert( ! PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 4, armyUnits = 210.0, warriors = 18, advantageScore = 90.0, cannons = 3, baseMorphing = false))
    assert( ! PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 2, armyUnits = 199.0, warriors = 18, advantageScore = 90.0, cannons = 3, baseMorphing = false))
    assert( ! PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 2, armyUnits = 210.0, warriors = 15, advantageScore = 90.0, cannons = 3, baseMorphing = false))
    assert( ! PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 2, armyUnits = 210.0, warriors = 18, advantageScore = 115.1, cannons = 3, baseMorphing = false))
    assert( ! PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 2, armyUnits = 210.0, warriors = 18, advantageScore = 90.0, cannons = 1, baseMorphing = false))
    assert( ! PvPStallExpand.shouldExpand(vsProtoss = true, miningBases = 2, armyUnits = 210.0, warriors = 18, advantageScore = 90.0, cannons = 3, baseMorphing = true))
  }

  test("weak total with mobile mass outgrows to the fourth base") {
    // Owner order (Steamhammer board 71 / 502): ArmyStrength at
    // or under 160 with ArmyStrengthUnits at or past 200 takes
    // the next base from the first expansion to the fourth.
    assert(PvPStallExpand.weakMaxAdvantage == 160.0)
    assert(PvPStallExpand.weakMinMobileScore == 200.0)
    assert(PvPStallExpand.weakMaxBases == 4)
    assert(PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 1, advantageScore = 71.0, mobileScore = 502.0, baseMorphing = false))
    assert(PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 2, advantageScore = 160.0, mobileScore = 200.0, baseMorphing = false))
    assert(PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 3, advantageScore = 100.0, mobileScore = 300.0, baseMorphing = false))
    assert( ! PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 4, advantageScore = 71.0, mobileScore = 502.0, baseMorphing = false))
    assert( ! PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 0, advantageScore = 71.0, mobileScore = 502.0, baseMorphing = false))
    assert( ! PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 2, advantageScore = 160.1, mobileScore = 502.0, baseMorphing = false))
    assert( ! PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 2, advantageScore = 71.0, mobileScore = 199.9, baseMorphing = false))
    assert( ! PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 2, advantageScore = 71.0, mobileScore = 502.0, baseMorphing = true))
  }
}
