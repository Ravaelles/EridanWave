package Gameplans.Protoss.PvT

import org.scalatest.funsuite.AnyFunSuite

class PvTOpenersSuite extends AnyFunSuite {

  test("greedy expansion vs mech Terran: strong dragoon count expands under four bases (owner order 2026-12-29)") {
    def greedy(enemyIsTerran: Boolean = true, asu: Double = 145.0, dragoons: Int = 6,
               enemyVultures: Int = 2, enemySiegeTanks: Int = 1,
               completeBases: Int = 2, buildingBases: Int = 0): Boolean =
      PvTOpeners.greedyExpandVsMechApplies(enemyIsTerran, asu, dragoons, enemyVultures, enemySiegeTanks, completeBases, buildingBases)
    assert(PvTOpeners.greedyExpandMinArmyStrengthUnits == 145.0)
    assert(PvTOpeners.greedyExpandMinDragoons == 6)
    assert(PvTOpeners.greedyExpandMinVultures == 2)
    assert(PvTOpeners.greedyExpandMinSiegeTanks == 1)
    assert(PvTOpeners.greedyExpandMaxBases == 4)
    assert(PvTOpeners.greedyExpandReason == "GreedyExpansVsMechTerran")
    assert(greedy())
    assert(greedy(completeBases = 3))
    assert( ! greedy(enemyIsTerran = false))
    assert( ! greedy(asu = 144.9))
    assert( ! greedy(dragoons = 5))
    assert( ! greedy(enemyVultures = 1))
    assert( ! greedy(enemySiegeTanks = 0))
    // at the cap, or already expanding: no pile-on
    assert( ! greedy(completeBases = 4))
    assert( ! greedy(completeBases = 3, buildingBases = 1))
    assert( ! greedy(completeBases = 2, buildingBases = 1))
  }
}
