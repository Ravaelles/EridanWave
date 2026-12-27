package Tactic.Missions.evaluation

import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

class KillCreditsSuite extends AnyFunSuite {

  test("a kill by an unbooked hull books nothing (review fix: one seam)") {
    // Buildings, munitions and unknown ids carry no line: noteKill's
    // born guard is the only booking gate - a cannon's kill logs
    // its decision row in UnitTracker but books no bounty here.
    KillCredits.reset()
    val total = KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    assert(total == 0.0)
    assert(KillCredits.balanceOf(7) == 0.0)
    assert(KillCredits.summaryLines.isEmpty)
  }

  test("bounties accumulate on one killer") {
    KillCredits.reset()
    KillCredits.noteBirthDebt(unitId = 7, Protoss.DarkTemplar)
    KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    val total = KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    assert(total == -UnitBounty.weightedOf(Protoss.DarkTemplar) + 2 * UnitBounty.weightedOf(Zerg.Zergling))
  }

  test("unknown units and classes read zero") {
    KillCredits.reset()
    assert(KillCredits.balanceOf(4242) == 0.0)
    assert(KillCredits.classAverageOf(Protoss.DarkTemplar) == 0.0)
  }

  test("reset clears balances, averages and summary lines") {
    KillCredits.noteBirthDebt(unitId = 7, Protoss.DarkTemplar)
    KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    KillCredits.reset()
    assert(KillCredits.balanceOf(7) == 0.0)
    assert(KillCredits.classAverageOf(Protoss.DarkTemplar) == 0.0)
    assert(KillCredits.summaryLines.isEmpty)
  }

  test("birth books the debt once, whenever the hook lands") {
    // born-set semantics unchanged: one debt per hull per game, a
    // re-sight neither re-books nor resets earned bounties. (The
    // pre-birth-kill booking this suite used to pin is gone with
    // the born guard: every real killer is born-booked at
    // discovery, before it can fire.)
    KillCredits.reset()
    KillCredits.noteBirthDebt(unitId = 7, Protoss.DarkTemplar)
    KillCredits.noteKill(killerId = 7, Zerg.Zergling)
    val expected = UnitBounty.weightedOf(Zerg.Zergling) - UnitBounty.weightedOf(Protoss.DarkTemplar)
    assert(KillCredits.balanceOf(7) == expected)
    assert(KillCredits.classAverageOf(Protoss.DarkTemplar) == expected)
    // and a re-sight does not book it twice
    KillCredits.noteBirthDebt(unitId = 7, Protoss.DarkTemplar)
    assert(KillCredits.balanceOf(7) == expected)
  }

  test("summary lines carry per-class averages with produced counts, sorted") {
    KillCredits.reset()
    assert(KillCredits.summaryLines.isEmpty)
    KillCredits.noteBirthDebt(unitId = 1, Protoss.DarkTemplar)
    KillCredits.noteBirthDebt(unitId = 2, Protoss.DarkTemplar)
    KillCredits.noteKill(killerId = 1, Protoss.Zealot)
    KillCredits.noteBirthDebt(unitId = 3, Protoss.Zealot)
    val lines = KillCredits.summaryLines
    assert(lines.size == 2)
    // DT: (-275 + 100) and -275 -> avg -225 over n=2; Zealot: -100 n=1
    assert(lines.exists(_.contains("balance Dark Templar avg=-225 n=2")), lines.toString())
    assert(lines.exists(_.contains("balance Zealot avg=-100 n=1")), lines.toString())
    assert(lines == lines.sortBy(_.split(' ')(1)), "summary lines sorted by class name")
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
  }

  test("the earliest committed blow kills, not the furthest-future bullet") {
    // Review fix (UnitTracker attribution): a zealot swing connecting
    // at frame 100 beats a dragoon bullet landing at 105; the old
    // sortBy(-onFrame) credited the bullet.
    val killingSwing = (1, 100, true, false)   // zealot, committed now
    val lateBullet   = (2, 105, true, false)   // dragoon, in flight
    val prediction   = (3, 90, false, false)   // uncommitted sim future
    assert(KillCredits.killingSourceId(Seq(lateBullet, killingSwing)).contains(1))
    assert(KillCredits.killingSourceId(Seq(prediction, lateBullet, killingSwing)).contains(1))
    // guaranteed counts with committed even when not marked committed
    assert(KillCredits.killingSourceId(Seq((2, 105, false, true), (1, 110, false, true))).contains(2))
    // nothing committed: earliest landing wins
    assert(KillCredits.killingSourceId(Seq((2, 105, false, false), (1, 108, false, false))).contains(2))
    assert(KillCredits.killingSourceId(Seq.empty).isEmpty)
  }

  test("only non-building hulls carry a balance (no Assimilator lines)") {
    // Owner order 2026-12-26: balance lines are for combat hulls
    // only - no buildings ("balance Assimilator avg=-100 n=1" was
    // the complaint), no scarabs/interceptors (parent's ammunition).
    KillCredits.reset()
    assert( ! KillCredits.balanceApplies(Protoss.Assimilator))
    assert(KillCredits.balanceApplies(Protoss.Dragoon))
    assert( ! KillCredits.balanceApplies(Protoss.Scarab))
    assert( ! KillCredits.balanceApplies(Protoss.Interceptor))
    KillCredits.noteBirthDebt(unitId = 1, Protoss.Assimilator)
    KillCredits.noteBirthDebt(unitId = 2, Protoss.Scarab)
    KillCredits.noteBirthDebt(unitId = 3, Protoss.Interceptor)
    KillCredits.noteBirthDebt(unitId = 4, Protoss.Nexus)
    KillCredits.noteBirthDebt(unitId = 5, Protoss.Zealot)
    assert(KillCredits.balanceOf(1) == 0.0)
    assert(KillCredits.balanceOf(4) == 0.0)
    assert(KillCredits.summaryLines.map(_.split(' ')(1)) == Seq("Zealot"))
  }

  test("kills credit the killer on top of the debt") {
    KillCredits.reset()
    KillCredits.noteBirthDebt(unitId = 7, Protoss.DarkTemplar)
    val total = KillCredits.noteKill(killerId = 7, victimClass = Protoss.Zealot)
    assert(total == -UnitBounty.weightedOf(Protoss.DarkTemplar) + UnitBounty.weightedOf(Protoss.Zealot))
    assert(KillCredits.balanceOf(7) == total)
  }

  test("credited owner: booked killer wins, scarab kills credit the launching Reaver (owner order 2026-12-27)") {
    assert(KillCredits.creditedOwnerId(killerId = 7, killerBooked = true, scarabOwnerId = Some(9)).contains(7))
    assert(KillCredits.creditedOwnerId(killerId = 42, killerBooked = false, scarabOwnerId = Some(9)).contains(9))
    assert(KillCredits.creditedOwnerId(killerId = 42, killerBooked = false, scarabOwnerId = None).isEmpty)
  }

  test("scarab launches debit the parent Reaver; scarab kills credit it (owner order 2026-12-27)") {
    KillCredits.reset()
    KillCredits.noteBirthDebt(unitId = 9, Protoss.Reaver)
    val birth = -UnitBounty.weightedOf(Protoss.Reaver)
    assert(KillCredits.balanceOf(9) == birth)
    // Two launches: each scarab costs its weighted price (75m).
    KillCredits.noteScarabLaunch(reaverId = 9)
    KillCredits.noteScarabLaunch(reaverId = 9)
    assert(KillCredits.balanceOf(9) == birth - 2 * UnitBounty.weightedOf(Protoss.Scarab))
    // Unbooked launch parents book nothing.
    KillCredits.noteScarabLaunch(reaverId = 99)
    assert(KillCredits.balanceOf(99) == 0.0)
    // A scarab kill (killer id 42 = the scarab, owner 9) credits the Reaver.
    val total = KillCredits.noteKill(killerId = 42, victimClass = Protoss.Zealot, scarabOwnerId = Some(9))
    assert(total == birth - 2 * UnitBounty.weightedOf(Protoss.Scarab) + UnitBounty.weightedOf(Protoss.Zealot))
    assert(KillCredits.balanceOf(9) == total)
    // The scarab's own id never carries a line.
    assert(KillCredits.balanceOf(42) == 0.0)
    assert(KillCredits.summaryLines.exists(_.contains("balance Reaver")))
  }
}
