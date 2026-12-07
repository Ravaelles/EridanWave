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

  test("nearly dead hulls never bill volleys - they flee, never duel (4+3Zeal)") {
    // Owner order: totalHp at or under the floor means running, so the
    // loaded gun it carries home counts nowhere - not as starvation.
    assert(VolleyWaste.fleeingHp == 40)
    DuelStarvation.reset()
    DuelStarvation.bump(7, "Zealot", claimed = true, loadedGun = true, firable = true, totalHealth = 40)
    DuelStarvation.bump(7, "Zealot", claimed = true, loadedGun = true, firable = true, totalHealth = 3)
    DuelStarvation.bump(9, "Zealot", claimed = true, loadedGun = true, firable = true, totalHealth = 41)
    val report = DuelStarvation.summary()
    assert( ! report.contains("#7"), report)
    assert(report.contains("Zealot #9 1f lost"), report)
  }
}
