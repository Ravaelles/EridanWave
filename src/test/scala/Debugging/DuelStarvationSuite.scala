package Debugging

import org.scalatest.funsuite.AnyFunSuite

class DuelStarvationSuite extends AnyFunSuite {

  test("voted-but-slept duels count lost volleys, unvoted sleep stays quiet") {
    DuelStarvation.reset()
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = true, firable = true)
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = true, firable = false)
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = false, firable = false)
    DuelStarvation.bump(9, "Dragoon", claimed = false, loadedGun = true, firable = true)
    val report = DuelStarvation.summary()
    assert(report.contains("Dragoon #7 1f lost"))
    assert(report.contains("loaded 2f"))
    assert(report.contains("cooling 1f"))
    assert( ! report.contains("#9"))
  }

  test("loaded sleep with nothing to shoot stays quiet") {
    // March-out with hot guns and no hittable in reach is rhythm,
    // never a lost volley - the box stays shut instead of crying
    // starvation over a walk.
    DuelStarvation.reset()
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = true, firable = false)
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = false, firable = false)
    assert(DuelStarvation.summary() == "### Duel starvation: none")
  }

  test("reset clears the board for the next game") {
    DuelStarvation.reset()
    DuelStarvation.bump(7, "Dragoon", claimed = true, loadedGun = true, firable = true)
    DuelStarvation.reset()
    assert(DuelStarvation.summary() == "### Duel starvation: none")
  }
}
