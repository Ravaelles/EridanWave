package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class RetreatSuite extends AnyFunSuite {

  test("retreat destinations clamp to fifteen tiles of the choke center") {
    assert(Retreat.retreatChokeRadiusTiles == 15.0)
    val center = Pixel(0, 0)
    // inside the ring: unchanged
    assert(Retreat.clampToChoke(Pixel(100, 0), center) == Pixel(100, 0))
    assert(Retreat.clampToChoke(Pixel(480, 0), center) == Pixel(480, 0))
    assert(Retreat.clampToChoke(center, center) == center)
    // outside: pulled onto the ring along the way to the destination
    assert(Retreat.clampToChoke(Pixel(1000, 0), center) == Pixel(480, 0))
    assert(Retreat.clampToChoke(Pixel(0, -960), center) == Pixel(0, -480))
  }
}
