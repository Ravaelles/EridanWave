package Information.Battles.Types

import org.scalatest.funsuite.AnyFunSuite

class ChokeProximityPenaltySuite extends AnyFunSuite {

  private def penalizes(chokeDistTiles: Double = ChokeProximityPenalty.proximityTiles): Boolean =
    ChokeProximityPenalty.shouldPenalize(chokeDistTiles)

  test("a centroid at the choke mouth fights the bar hiked") {
    assert(ChokeProximityPenalty.proximityTiles == 7.5)
    assert(ChokeProximityPenalty.penaltyDelta == 0.3)
    assert(penalizes())
  }

  test("seven and a half tiles out is past the mouth") {
    assert(penalizes(chokeDistTiles = ChokeProximityPenalty.proximityTiles - 0.1))
    assert( ! penalizes(chokeDistTiles = ChokeProximityPenalty.proximityTiles + 0.1))
  }
}
