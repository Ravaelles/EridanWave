package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class CornerAntiStuckGuardSuite extends AnyFunSuite {

  test("the guard slides destinations out of the trap square") {
    assert(CornerAntiStuckGuard.guard(Pixel(100, 100), 1024, 1024) == Pixel(100, 10 * 32))
    assert(CornerAntiStuckGuard.guard(Pixel(512, 512), 1024, 1024) == Pixel(512, 512))
    assert(CornerAntiStuckGuard.defaultTiles == 10.0)
  }
}
