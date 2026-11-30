package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class ArtilleryKeepOffSuite extends AnyFunSuite {

  test("a fresh hull keeps 13.2, a dying one 15.2") {
    assert(ArtilleryKeepOff.keepOffTiles(0.0) == 13.2)
    assert(ArtilleryKeepOff.keepOffTiles(1.0) == 15.2)
    assert(ArtilleryKeepOff.keepOffTiles(0.5) == 14.2)
  }

  test("the edge is sharp: inside yields, the line itself holds") {
    assert(ArtilleryKeepOff.shouldYield(13.1, 0.0))
    assert( ! ArtilleryKeepOff.shouldYield(13.2, 0.0))
    assert(ArtilleryKeepOff.shouldYield(15.1, 1.0))
    assert( ! ArtilleryKeepOff.shouldYield(15.2, 1.0))
  }

  test("the yield latches a tile past the line before the duel resumes") {
    val id = 424242
    assert(ArtilleryKeepOff.yieldLatched(id, distTiles = 13.1, wound01 = 0.0))
    assert(ArtilleryKeepOff.yieldLatched(id, distTiles = 13.6, wound01 = 0.0))
    assert( ! ArtilleryKeepOff.yieldLatched(id, distTiles = 14.3, wound01 = 0.0))
    assert( ! ArtilleryKeepOff.yieldLatched(id, distTiles = 13.6, wound01 = 0.0))
  }

  test("the fallback steps one tile past the line") {
    val own = Pixel(800, 500)
    val threat = Pixel(800, 500 - 10 * 32)
    val dest = ArtilleryKeepOff.fallback(own, threat, ArtilleryKeepOff.keepOffTiles(0.0))
    val legTiles = own.pixelDistance(dest) / 32.0
    assert(math.abs(legTiles - (13.2 + 1.0)) < 0.05, f"leg $legTiles%.2f != 14.2")
    assert(dest.y > own.y, "fallback must run away from the gun")
  }
}
