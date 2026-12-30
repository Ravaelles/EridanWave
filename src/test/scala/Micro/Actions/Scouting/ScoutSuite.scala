package Micro.Actions.Scouting

import org.scalatest.funsuite.AnyFunSuite

class ScoutSuite extends AnyFunSuite {

  test("workers at fifteen or less total HP never scout or block construction (owner order 2026-12-30)") {
    // A hurt worker sent to scout/block trades its remaining
    // hull for information a healthy probe (or the army itself)
    // gathers better - at/below the floor the scout duties
    // stand down entirely. Combat scouts are unaffected.
    def allowed(isScout: Boolean = true, isWorker: Boolean = true, totalHp: Int = 16): Boolean =
      Scout.scoutAllowedApplies(isScout, isWorker, totalHp)
    assert(Scout.scoutMinTotalHp == 15)
    assert(allowed())
    assert(allowed(totalHp = 180))
    assert( ! allowed(totalHp = 15))
    assert( ! allowed(totalHp = 1))
    assert( ! allowed(isScout = false))
    // non-worker scouts (zealot scouts) keep their duties at any HP
    assert(allowed(isWorker = false, totalHp = 1))
    assert(allowed(isWorker = false, totalHp = 15))
  }
}
