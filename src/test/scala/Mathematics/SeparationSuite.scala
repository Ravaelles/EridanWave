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

  test("awayFrom lands just past minTiles along the ray from the older hull through us") {
    // minTiles*32 + half-tile overshoot (integer rounding guard)
    assert(Separation.awayFrom(us = Pixel(160, 0), them = Pixel(0, 0), minTiles = 15.0) == Pixel(496, 0))
    assert(Separation.awayFrom(us = Pixel(0, 160), them = Pixel(0, 0), minTiles = 15.0) == Pixel(0, 496))
  }

  test("gate and destination compose: arriving at awayFrom satisfies shouldSpread (B1 refire loop)") {
    // Review fix B1: callers gate on CENTER distance (Neighbor.
    // distTiles) and awayFrom lands exactly minTiles center-to-
    // center - at the destination the gate must be false, or the
    // leg re-claims move-to-self every cycle forever.
    val them = Pixel(0, 0)
    val us = Pixel(160, 96)
    val dest = Separation.awayFrom(us, them, minTiles = 15.0)
    val centerDistTiles = dest.pixelDistance(them) / 32.0
    assert(centerDistTiles >= 15.0)
    assert( ! Separation.shouldSpread(usId = 5, olderId = 3, distTiles = centerDistTiles, minTiles = 15.0))
    // and just inside the minimum the gate still fires
    assert(Separation.shouldSpread(usId = 5, olderId = 3, distTiles = 14.9, minTiles = 15.0))
  }

  test("a hull that is shooting or about to holds its firing line") {
    assert(Separation.holdForAttack(hasTarget = true, coolingDown = false))
    assert(Separation.holdForAttack(hasTarget = false, coolingDown = true))
    assert( ! Separation.holdForAttack(hasTarget = false, coolingDown = false))
  }
}
