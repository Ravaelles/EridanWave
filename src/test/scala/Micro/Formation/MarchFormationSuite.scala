package Micro.Formation

import org.scalatest.funsuite.AnyFunSuite

class MarchFormationSuite extends AnyFunSuite {

  test("no enemy nearby keeps every march slot ahead of the centroid") {
    // Owner order (march stutter fix): the carrot stays at least four
    // tiles ahead of the donkey, so hulls keep walking instead of
    // stopping on slots that sit behind them. The arc's rear-most slot
    // sits one tile behind the apex, and a path tile center can lag the
    // centroid inside its own tile: the floor covers all three.
    assert(MarchFormation.leadTiles == 4.0)
    assert(MarchFormation.arcBackTiles == 1.0)
    assert(MarchFormation.tileSlackTiles == 1.0)
    assert(MarchFormation.minApexStepTiles == 6)
    assert(MarchFormation.slotLeadTiles(MarchFormation.minApexStepTiles) >= MarchFormation.leadTiles)
    assert(MarchFormation.slotLeadTiles(MarchFormation.minApexStepTiles - 1) < MarchFormation.leadTiles)
  }

  test("the carrot floor raises only a short no-enemy march step") {
    assert(MarchFormation.apexStepTiles(paceStepTiles = 3, noFoeNearby = true) == MarchFormation.minApexStepTiles)
    assert(MarchFormation.apexStepTiles(paceStepTiles = 5, noFoeNearby = true) == MarchFormation.minApexStepTiles)
    assert(MarchFormation.apexStepTiles(paceStepTiles = 6, noFoeNearby = true) == 6)
    assert(MarchFormation.apexStepTiles(paceStepTiles = 8, noFoeNearby = true) == 8)
  }

  test("an enemy nearby or another formation style keeps the pace step untouched") {
    assert(MarchFormation.apexStepTiles(paceStepTiles = 3, noFoeNearby = false) == 3)
    assert(MarchFormation.apexStepTiles(paceStepTiles = 1, noFoeNearby = false) == 1)
    assert(MarchFormation.carrotActive(FormationStyleMarch, noFoeNearby = true))
    assert( ! MarchFormation.carrotActive(FormationStyleMarch, noFoeNearby = false))
    assert( ! MarchFormation.carrotActive(FormationStyleEngage, noFoeNearby = true))
    assert( ! MarchFormation.carrotActive(FormationStyleGuard, noFoeNearby = true))
    assert( ! MarchFormation.carrotActive(FormationStyleDisengage, noFoeNearby = true))
  }
}
