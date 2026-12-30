package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class RetreatExceptionsSuite extends AnyFunSuite {

  test("PvZ: no retreat while a Zerg stands inside six tiles of any of our buildings (owner order 2026-12-30)") {
    // A Zerg inside six tiles of any of our buildings is at the
    // base itself - the defense is the retreat trigger's ground:
    // hulls fight from the base line instead of backing through
    // the mineral line they guard. Strictly closer than six.
    def banned(enemyIsZerg: Boolean = true, nearestOurBuildingTiles: Double = 5.0): Boolean =
      RetreatExceptions.pvzBaseGuardApplies(enemyIsZerg, nearestOurBuildingTiles)
    assert(RetreatExceptions.pvzBaseGuardTiles == 6.0)
    assert(banned())
    assert(banned(nearestOurBuildingTiles = 0.0))
    assert(banned(nearestOurBuildingTiles = 5.99))
    assert( ! banned(nearestOurBuildingTiles = 6.0))
    assert( ! banned(nearestOurBuildingTiles = 6.1))
    assert( ! banned(nearestOurBuildingTiles = Double.PositiveInfinity))
    assert( ! banned(enemyIsZerg = false))
  }

  test("PvT: no retreat with eleven-plus combat units while a Siege Tank sits inside eighteen tiles of the natural choke (owner order 2026-12-30)") {
    // The tank at the natural choke is shelling the expansion
    // itself: with a real army (>10 combat units) the line
    // stands and answers instead of backing off the natural.
    // Strictly inside eighteen tiles; ten units is not enough.
    def banned(enemyIsTerran: Boolean = true, combatUnits: Int = 11, nearestTankToNaturalChokeTiles: Double = 17.0): Boolean =
      RetreatExceptions.pvtNaturalTankGuardApplies(enemyIsTerran, combatUnits, nearestTankToNaturalChokeTiles)
    assert(RetreatExceptions.pvtNaturalTankGuardTiles == 18.0)
    assert(RetreatExceptions.pvtNaturalTankGuardMinCombatUnits == 10)
    assert(banned())
    assert(banned(combatUnits = 40, nearestTankToNaturalChokeTiles = 0.0))
    assert(banned(nearestTankToNaturalChokeTiles = 17.99))
    assert( ! banned(nearestTankToNaturalChokeTiles = 18.0))
    assert( ! banned(combatUnits = 10))
    assert( ! banned(combatUnits = 3))
    assert( ! banned(enemyIsTerran = false))
    assert( ! banned(nearestTankToNaturalChokeTiles = Double.PositiveInfinity))
  }
}
