package Lifecycle

import Utilities.Time.Seconds
import org.scalatest.funsuite.AnyFunSuite

class MannersSuite extends AnyFunSuite {

  test("GG fires only when crushed: time, strength, ratio and mass all hold") {
    // Owner order 2026-12-26 (from Atlantis' GG commander): leave
    // a lost game immediately instead of computing the mop-up.
    def gg(frame: Int = Seconds(400)(), strength: Double = 8.0, workers: Int = 20,
           enemyCombat: Int = 15, ourCombat: Int = 1): Boolean =
      Manners.ggApplies(frame, strength, workers, enemyCombat, ourCombat)
    assert(Manners.ggMinFrameSeconds == 400)
    assert(Manners.ggMaxArmyStrength == 8.0)
    assert(Manners.ggMinEnemyCombatUnits == 15)
    assert(gg())
    // workers alone crushed (no workers left) also qualifies
    assert(gg(strength = 50.0, workers = 10))
    assert(gg(strength = 50.0, workers = 0, ourCombat = 0, enemyCombat = 40))
    // time floor: no GG in the opening four minutes, however bad
    assert( ! gg(frame = Seconds(399)()))
    // strength/worker clause
    assert( ! gg(strength = 8.1, workers = 11))
    // enemy mass floor
    assert( ! gg(enemyCombat = 14, ourCombat = 1))
    // eight-to-one ratio bound: 2*8=16 > 15 does not qualify at 15 foes
    assert( ! gg(ourCombat = 2, enemyCombat = 15))
    assert(gg(ourCombat = 2, enemyCombat = 16))
    // own mass ceiling: combat + workers over thirty plays on
    assert( ! gg(workers = 29, ourCombat = 2, enemyCombat = 100))
    assert(gg(workers = 28, ourCombat = 2, enemyCombat = 100))
  }
}
