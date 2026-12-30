package Macro.Gathering

import org.scalatest.funsuite.AnyFunSuite

class GatheringSuite extends AnyFunSuite {

  test("no NEW mineral orders into a field with two-plus ground enemies within twelve tiles (owner order 2026-12-30)") {
    // Transfers to a natural/expansion being camped by ground
    // units walk fresh miners into the guns. The main base is
    // exempt (its workers stay regardless - the ban governs
    // new assignments elsewhere, not mining under threat at
    // home, which Gather's own threat logic owns).
    def blocked(isMainBase: Boolean = false, groundEnemiesWithin12: Int = 2): Boolean =
      Gathering.mineralAssignmentBlocked(isMainBase, groundEnemiesWithin12)
    assert(Gathering.mineralThreatRadiusTiles == 12.0)
    assert(Gathering.mineralThreatMaxGroundEnemies == 2)
    assert(blocked())
    assert(blocked(groundEnemiesWithin12 = 9))
    assert( ! blocked(groundEnemiesWithin12 = 1))
    assert( ! blocked(groundEnemiesWithin12 = 0))
    assert( ! blocked(isMainBase = true, groundEnemiesWithin12 = 9))
  }

  test("gas pump worker cap is five (owner order 2026-12-29)") {
    assert(Gathering.maxGasWorkersPerPump == 5)
    // room below the cap, none at or above it
    assert(Gathering.gasPumpHasRoom(0))
    assert(Gathering.gasPumpHasRoom(3))
    assert(Gathering.gasPumpHasRoom(4))
    assert( ! Gathering.gasPumpHasRoom(5))
    assert( ! Gathering.gasPumpHasRoom(6))
    assert( ! Gathering.gasPumpHasRoom(20))
  }
}
