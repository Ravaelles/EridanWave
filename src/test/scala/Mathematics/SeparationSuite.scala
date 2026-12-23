package Mathematics

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class SeparationSuite extends AnyFunSuite {

  test("only older neighbors count, and the nearest older one partners") {
    val others = Seq(
      Separation.Neighbor(id = 9, Pixel(320, 0), distTiles = 10.0),
      Separation.Neighbor(id = 3, Pixel(160, 0), distTiles = 5.0),
      Separation.Neighbor(id = 7, Pixel(96, 0), distTiles = 3.0))
    // us id 5: older are 3 only (7 and 9 are newer) - partner is 3 despite 7 closer
    assert(Separation.partner(usId = 5, others).map(_.id).contains(3))
    // nobody older: no partner
    assert(Separation.partner(usId = 1, others).isEmpty)
    assert(Separation.partner(usId = 5, Seq.empty).isEmpty)
  }

  test("spread fires only for the newer hull inside the minimum distance") {
    assert(Separation.shouldSpread(usId = 5, olderId = 3, distTiles = 4.9, minTiles = 5.0))
    assert( ! Separation.shouldSpread(usId = 5, olderId = 3, distTiles = 5.0, minTiles = 5.0))
    assert( ! Separation.shouldSpread(usId = 3, olderId = 5, distTiles = 1.0, minTiles = 5.0))
  }

  test("awayFrom lands minTiles along the ray from the older hull through us") {
    assert(Separation.awayFrom(us = Pixel(160, 0), them = Pixel(0, 0), minTiles = 15.0) == Pixel(480, 0))
    assert(Separation.awayFrom(us = Pixel(0, 160), them = Pixel(0, 0), minTiles = 15.0) == Pixel(0, 480))
  }

  test("a hull that is shooting or about to holds its firing line") {
    assert(Separation.holdForAttack(hasTarget = true, coolingDown = false))
    assert(Separation.holdForAttack(hasTarget = false, coolingDown = true))
    assert( ! Separation.holdForAttack(hasTarget = false, coolingDown = false))
  }
}
