package Gameplans.Protoss.PvZ.policy

import org.scalatest.funsuite.AnyFunSuite

class PvZStallExpandSuite extends AnyFunSuite {

  test("a strong stalled army outgrows instead of grinding") {
    // Owner order: past two hundred skim units and fifteen warriors with
    // the edge at or below 115 against two Sunkens, two or three mining
    // bases take the next one - a fortified Zerg base is outgrown, not
    // stormed.
    assert(PvZStallExpand.profile.armyUnits == 200.0)
    assert(PvZStallExpand.profile.warriors == 15)
    assert(PvZStallExpand.profile.advantage == 115.0)
    assert(PvZStallExpand.profile.minBases == 2)
    assert(PvZStallExpand.profile.maxBases == 3)
    assert(PvZStallExpand.profile.fortifications == 2)
    assert(PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 2, armyUnits = 254.0, warriors = 20, advantageScore = 86.0, sunkens = 2, baseMorphing = false))
    assert(PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 3, armyUnits = 300.0, warriors = 30, advantageScore = 100.0, sunkens = 5, baseMorphing = false))
  }

  test("the weak, the winning, the unfortified and the mid-morph never trigger it") {
    assert( ! PvZStallExpand.shouldExpand(vsZerg = false, miningBases = 2, armyUnits = 254.0, warriors = 20, advantageScore = 86.0, sunkens = 2, baseMorphing = false))
    assert( ! PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 1, armyUnits = 254.0, warriors = 20, advantageScore = 86.0, sunkens = 2, baseMorphing = false))
    assert( ! PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 4, armyUnits = 254.0, warriors = 20, advantageScore = 86.0, sunkens = 2, baseMorphing = false))
    assert( ! PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 2, armyUnits = 199.0, warriors = 20, advantageScore = 86.0, sunkens = 2, baseMorphing = false))
    assert( ! PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 2, armyUnits = 254.0, warriors = 15, advantageScore = 86.0, sunkens = 2, baseMorphing = false))
    assert( ! PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 2, armyUnits = 254.0, warriors = 20, advantageScore = 115.1, sunkens = 2, baseMorphing = false))
    assert( ! PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 2, armyUnits = 254.0, warriors = 20, advantageScore = 86.0, sunkens = 1, baseMorphing = false))
    assert( ! PvZStallExpand.shouldExpand(vsZerg = true, miningBases = 2, armyUnits = 254.0, warriors = 20, advantageScore = 86.0, sunkens = 2, baseMorphing = true))
  }

  test("weak total with mobile mass outgrows to the fourth base (Zerg copy)") {
    // Owner order: same rule as the mirror, recorded separately
    // with Zerg-owned numbers so either side tunes alone.
    assert(PvZStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 1, advantageScore = 71.0, mobileScore = 502.0, baseMorphing = false))
    assert(PvZStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 3, advantageScore = 160.0, mobileScore = 200.0, baseMorphing = false))
    assert( ! PvZStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 4, advantageScore = 71.0, mobileScore = 502.0, baseMorphing = false))
    assert( ! PvZStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 2, advantageScore = 160.1, mobileScore = 502.0, baseMorphing = false))
    assert( ! PvZStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 2, advantageScore = 71.0, mobileScore = 199.9, baseMorphing = false))
    assert( ! PvZStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases = 2, advantageScore = 71.0, mobileScore = 502.0, baseMorphing = true))
  }
}
