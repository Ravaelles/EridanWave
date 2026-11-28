package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class NoKiteBuildingsSuite extends AnyFunSuite {

  test("a building anchor holds instead of yielding") {
    assert(KiteEngine.holdAgainstBuildings(anchorIsBuilding = true))
    assert( ! KiteEngine.holdAgainstBuildings(anchorIsBuilding = false))
  }
}
