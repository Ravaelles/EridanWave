package Debugging

import org.scalatest.funsuite.AnyFunSuite

class DuelStarvationSuite extends AnyFunSuite {

  test("voted-but-slept duels count, unvoted sleep stays quiet") {
    DuelStarvation.reset()
    DuelStarvation.bump(7, "Dragoon", claimed = true)
    DuelStarvation.bump(7, "Dragoon", claimed = true)
    DuelStarvation.bump(9, "Dragoon", claimed = false)
    val report = DuelStarvation.summary()
    assert(report.contains("Dragoon #7 2f"))
    assert( ! report.contains("#9"))
  }

  test("reset clears the board for the next game") {
    DuelStarvation.reset()
    DuelStarvation.bump(7, "Dragoon", claimed = true)
    DuelStarvation.reset()
    assert(DuelStarvation.summary() == "### Duel starvation: none")
  }
}
