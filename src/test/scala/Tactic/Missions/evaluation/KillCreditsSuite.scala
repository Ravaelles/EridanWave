package Tactic.Missions.evaluation

import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

class KillCreditsSuite extends AnyFunSuite {

  test("a kill books its bounty on an unknown killer") {
    KillCredits.reset()
    val total = KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    assert(total == UnitBounty.weightedOf(Zerg.Zergling))
    assert(KillCredits.balanceOf(7) == total)
  }

  test("bounties accumulate on one killer") {
    KillCredits.reset()
    KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    val total = KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    assert(total == 2 * UnitBounty.weightedOf(Zerg.Zergling))
  }

  test("unknown units and classes read zero") {
    KillCredits.reset()
    assert(KillCredits.balanceOf(4242) == 0.0)
    assert(KillCredits.classAverageOf(Protoss.DarkTemplar) == 0.0)
    assert(KillCredits.recentAverageOf(Protoss.DarkTemplar, 2) == 0.0)
  }

  test("reset clears balances and averages") {
    KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    KillCredits.reset()
    assert(KillCredits.balanceOf(7) == 0.0)
  }

  test("short names strip the race prefix") {
    assert(KillCredits.shortName(Protoss.DarkTemplar) == "Dark Templar")
    assert(KillCredits.shortName(Zerg.Zergling) == "Zergling")
  }

  test("birth books the build debt once per hull") {
    KillCredits.reset()
    KillCredits.noteBirthDebt(unitId = 1, Protoss.Dragoon)
    assert(KillCredits.balanceOf(1) == -UnitBounty.weightedOf(Protoss.Dragoon))
    assert(KillCredits.classAverageOf(Protoss.Dragoon) == -UnitBounty.weightedOf(Protoss.Dragoon))
  }

  test("re-birth keeps earned bounties and counts the hull once") {
    KillCredits.reset()
    KillCredits.noteBirthDebt(unitId = 1, Protoss.Dragoon)
    KillCredits.noteKill(killerId = 1, victimClass = Protoss.Zealot)
    val earned = KillCredits.balanceOf(1)
    // Re-sight, same hull, same id: debt must not reset the book and
    // the hull must not weigh twice in the class averages.
    KillCredits.noteBirthDebt(unitId = 1, Protoss.Dragoon)
    assert(KillCredits.balanceOf(1) == earned)
    assert(KillCredits.classAverageOf(Protoss.Dragoon) == earned)
    assert(KillCredits.recentAverageOf(Protoss.Dragoon, 10) == earned)
  }

  test("kills credit the killer on top of the debt") {
    KillCredits.reset()
    KillCredits.noteBirthDebt(unitId = 7, Protoss.DarkTemplar)
    val total = KillCredits.noteKill(killerId = 7, victimClass = Protoss.Zealot)
    assert(total == -UnitBounty.weightedOf(Protoss.DarkTemplar) + UnitBounty.weightedOf(Protoss.Zealot))
    assert(KillCredits.balanceOf(7) == total)
  }
}
