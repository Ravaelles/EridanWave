package Micro.Actions.Protoss.Corsair

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BeCorsairSuite extends AnyFunSuite {

  test("a dying corsair turns at ten tiles, a fresh one skates at three") {
    assert(BeCorsair.fleeTurnTiles(healthFraction = 0.2) == 10.0)
    assert(BeCorsair.fleeTurnTiles(healthFraction = 0.34) == 10.0)
    assert(BeCorsair.fleeTurnTiles(healthFraction = 0.35) == 3.0)
    assert(BeCorsair.fleeTurnTiles(healthFraction = 0.9) == 3.0)
    assert(BeCorsair.fleeApplies(healthFraction = 0.2, nearestThreatTiles = 9.0))
    assert( ! BeCorsair.fleeApplies(healthFraction = 0.9, nearestThreatTiles = 9.0))
    assert(BeCorsair.fleeApplies(healthFraction = 0.9, nearestThreatTiles = 3.0))
  }

  test("flee focus is the centroid of the three nearest threats inside ten tiles") {
    val own = Pixel(0, 0)
    val foes = Seq(Pixel(320, 0), Pixel(0, 320), Pixel(-320, 0), Pixel(0, -320), Pixel(3200, 0))
    // four equidistant threats: the first three by distance (stable order) centroid
    assert(BeCorsair.fleeFocus(own, foes).contains(Pixel(0, 106)))
    // nothing inside ten tiles: no flee focus
    assert(BeCorsair.fleeFocus(own, Seq(Pixel(3200, 0))).isEmpty)
    assert(BeCorsair.fleeFocus(own, Seq.empty).isEmpty)
  }

  test("hunting needs prey and at least half a hull") {
    assert(BeCorsair.huntApplies(healthFraction = 0.5, preyPresent = true))
    assert(BeCorsair.huntApplies(healthFraction = 1.0, preyPresent = true))
    assert( ! BeCorsair.huntApplies(healthFraction = 0.49, preyPresent = true))
    assert( ! BeCorsair.huntApplies(healthFraction = 1.0, preyPresent = false))
  }
}
