package Debugging

import org.scalatest.funsuite.AnyFunSuite

class DuelStarvationSuite extends AnyFunSuite {

  test("voted-but-slept duels count, unvoted sleep stays quiet") {
    DuelStarvation.reset()
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = true)
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = false)
    DuelStarvation.bump(9, "Dragoon", claimed = false, loadedGun = true)
    val report = DuelStarvation.summary()
    assert(report.contains("Dragoon #7 2f"))
    assert(report.contains("loaded 1f"))
    assert(report.contains("cooling 1f"))
    assert( ! report.contains("#9"))
  }

  test("reset clears the board for the next game") {
    DuelStarvation.reset()
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = true)
    DuelStarvation.reset()
    assert(DuelStarvation.summary() == "### Duel starvation: none")
  }
}
