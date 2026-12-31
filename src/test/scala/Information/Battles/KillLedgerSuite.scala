package Information.Battles

import org.scalatest.funsuite.AnyFunSuite

class KillLedgerSuite extends AnyFunSuite {

  private def fresh(): Unit = KillLedger.reset()

  test("killing a unit counts the kill and its mineral+gas price") {
    fresh()
    KillLedger.record(friendly = false, building = false, cost = 150)
    assert(KillLedger.killed == 1)
    assert(KillLedger.killedBuildings == 0)
    assert(KillLedger.killedResources == 150)
    assert(KillLedger.lost == 0)
  }

  test("resource cost weighs gas at one and a half (owner order 2026-12-30)") {
    // A Hydralisk is 75 minerals + 25 gas: at par with minerals
    // it books 100, at the 1.5 gas weight (UnitBounty harass
    // math, one home) it books 113 - gas is the scarce half of
    // every Zerg army and the ledger must say so. Zerglings
    // book per-pair halved (25), Dragoons 125 + 1.5*50 = 200.
    assert(KillLedger.costOf(ProxyBwapi.Races.Zerg.Hydralisk) == 113)
    assert(KillLedger.costOf(ProxyBwapi.Races.Protoss.Dragoon) == 200)
    assert(KillLedger.costOf(ProxyBwapi.Races.Zerg.Zergling) == 25)
    assert(KillLedger.costOf(ProxyBwapi.Races.Protoss.Zealot) == 100)
  }

  test("killing a building counts both the kill and the building") {
    fresh()
    KillLedger.record(friendly = false, building = true, cost = 400)
    assert(KillLedger.killed == 1)
    assert(KillLedger.killedBuildings == 1)
    assert(KillLedger.killedResources == 400)
  }

  test("losing our unit counts symmetrically") {
    fresh()
    KillLedger.record(friendly = true, building = false, cost = 125)
    assert(KillLedger.lost == 1)
    assert(KillLedger.killed == 0)
    assert(KillLedger.lostResources == 125)
  }

  test("balance is kills minus losses in resources") {
    fresh()
    KillLedger.record(friendly = false, building = false, cost = 300)
    KillLedger.record(friendly = true, building = false, cost = 100)
    assert(KillLedger.balance == 200)
  }

  test("deaths tally per class and render busiest first") {
    fresh()
    KillLedger.record(friendly = false, building = false, cost = 125, unitClassName = "Zealot")
    KillLedger.record(friendly = false, building = false, cost = 125, unitClassName = "Zealot")
    KillLedger.record(friendly = false, building = false, cost = 250, unitClassName = "Dragoon")
    KillLedger.record(friendly = true, building = false, cost = 100, unitClassName = "Probe")
    assert(KillLedger.killedByClass == Map("Zealot" -> 2, "Dragoon" -> 1))
    assert(KillLedger.lostByClass == Map("Probe" -> 1))
    assert(KillLedger.renderByClass(KillLedger.killedByClass) == "Zealot:2 Dragoon:1")
    assert(KillLedger.renderByClass(Map.empty) == "none")
    assert(KillLedger.shortClassName(ProxyBwapi.Races.Protoss.Dragoon) == "Dragoon")
    assert(KillLedger.shortClassName(ProxyBwapi.Races.Protoss.DarkTemplar) == "Dark Templar")
  }

  test("a losing trade shows a negative balance") {
    fresh()
    KillLedger.record(friendly = true, building = true, cost = 400)
    assert(KillLedger.balance == -400)
  }

  test("reset zeroes every counter") {
    KillLedger.record(friendly = false, building = true, cost = 999)
    KillLedger.record(friendly = true, building = false, cost = 999)
    KillLedger.reset()
    assert(KillLedger.killed == 0)
    assert(KillLedger.killedBuildings == 0)
    assert(KillLedger.lost == 0)
    assert(KillLedger.lostBuildings == 0)
    assert(KillLedger.killedResources == 0)
    assert(KillLedger.lostResources == 0)
    assert(KillLedger.balance == 0)
  }

  test("scarabs, eggs and spider mines are not counted as killed or lost (owner order 2026-12-31)") {
    // Munitions and morph shells are not units: a scarab that
    // detonates, an egg cleared mid-morph, a spider mine
    // stepped on - none of them book a kill, a loss, resources
    // or a by-class row.
    assert( ! KillLedger.countableDeath(ProxyBwapi.Races.Protoss.Scarab))
    assert( ! KillLedger.countableDeath(ProxyBwapi.Races.Zerg.Egg))
    assert( ! KillLedger.countableDeath(ProxyBwapi.Races.Zerg.LurkerEgg))
    assert( ! KillLedger.countableDeath(ProxyBwapi.Races.Terran.SpiderMine))
    assert(KillLedger.countableDeath(ProxyBwapi.Races.Protoss.Dragoon))
    assert(KillLedger.countableDeath(ProxyBwapi.Races.Protoss.Zealot))
    assert(KillLedger.countableDeath(ProxyBwapi.Races.Zerg.Zergling))
    assert(KillLedger.countableDeath(ProxyBwapi.Races.Zerg.Hydralisk))
    assert(KillLedger.countableDeath(ProxyBwapi.Races.Zerg.Drone))
  }
}
