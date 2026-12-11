package Micro.Actions.Combat.Decisioning.Formation

import org.scalatest.funsuite.AnyFunSuite

class AdjustLineMateSuite extends AnyFunSuite {

  test("mate-close holds inside the band") {
    assert(AdjustLineMate.closeStep(ownTiles = 0.0, bandTiles = 0.15) == 0.0)
    assert(AdjustLineMate.closeStep(ownTiles = 0.15, bandTiles = 0.15) == 0.0)
    assert(AdjustLineMate.closeStep(ownTiles = 0.1, bandTiles = 0.15) == 0.0)
  }

  test("mate-close walks the excess, landing on the band") {
    assert(math.abs(AdjustLineMate.closeStep(ownTiles = 0.2, bandTiles = 0.15) - 0.05) < 1e-9)
    assert(math.abs(AdjustLineMate.closeStep(ownTiles = 1.0, bandTiles = 0.15) - 0.85) < 1e-9)
  }
}
