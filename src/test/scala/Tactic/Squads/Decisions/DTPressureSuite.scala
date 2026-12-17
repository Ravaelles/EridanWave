package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class DTPressureSuite extends AnyFunSuite {

  test("the follow stands only against a blind Protoss with a blade out") {
    // Owner order: no enemy Observer complete and at least one
    // of our Dark Templars standing - vs Protoss only.
    assert(DTPressure.followRadiusTiles == 5.0)
    assert(DTPressure.active(vsProtoss = true, enemyObserversComplete = 0, ourCompleteDTs = 1))
    assert(DTPressure.active(vsProtoss = true, enemyObserversComplete = 0, ourCompleteDTs = 4))
    assert( ! DTPressure.active(vsProtoss = true, enemyObserversComplete = 1, ourCompleteDTs = 4))
    assert( ! DTPressure.active(vsProtoss = true, enemyObserversComplete = 0, ourCompleteDTs = 0))
    assert( ! DTPressure.active(vsProtoss = false, enemyObserversComplete = 0, ourCompleteDTs = 4))
  }
}
