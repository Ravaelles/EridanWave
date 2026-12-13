package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class AirStaticStandoffSuite extends AnyFunSuite {

  test("the latch engages at eight and releases past twelve") {
    // Owner order (Beta Star observer): a sharp edge flaps the eye on
    // the line - the latch engages at eight, holds through the band,
    // and releases past twelve. Fixed numbers, no wound band: the
    // wound legs own dying hulls, this owns the line for every hull.
    // Fresh ids: latch state is per unit, reset per game.
    assert(AirStaticStandoff.engageTiles == 8.0)
    assert(AirStaticStandoff.releaseTiles == 12.0)
    val u = 900001
    assert(AirStaticStandoff.keepOffLatched(u, 7.9))
    assert(AirStaticStandoff.keepOffLatched(u, 8.1))
    assert(AirStaticStandoff.keepOffLatched(u, 12.0))
    assert( ! AirStaticStandoff.keepOffLatched(u, 12.01))
    assert( ! AirStaticStandoff.keepOffLatched(u, 13.0))
  }

  test("a fresh hull outside eight never engages") {
    val u = 900002
    assert( ! AirStaticStandoff.keepOffLatched(u, 8.1))
    assert( ! AirStaticStandoff.keepOffLatched(u, 12.0))
    assert(AirStaticStandoff.keepOffLatched(u, 8.0))
  }

  test("the fallback runs six tiles out with the jitter on top") {
    val own = Pixel(800, 500)
    val threat = Pixel(800, 500 - 8 * 32)
    val dest = AirStaticStandoff.fallback(own, threat, 0.0, 0.0)
    val legTiles = own.pixelDistance(dest) / 32.0
    assert(math.abs(legTiles - AirStaticStandoff.fallbackTiles) < 0.05, f"leg $legTiles%.2f != 6")

    val jittered = AirStaticStandoff.fallback(own, threat, 2 * 32.0, -2 * 32.0)
    assert(jittered.x - dest.x == 64)
    assert(jittered.y - dest.y == -64)
  }

  test("the jitter stays inside its two-tile square") {
    (1 to 200).foreach(_ => {
      val j = AirStaticStandoff.randomJitterPx()
      assert(math.abs(j) <= AirStaticStandoff.jitterTiles * 32.0, f"jitter $j%.1fpx escapes +-2 tiles")
    })
  }

  test("an injected draw pins the jitter exactly") {
    assert(AirStaticStandoff.randomJitterPx(() => 0.0) == -2.0 * 32.0)
    assert(AirStaticStandoff.randomJitterPx(() => 0.5) == 0.0)
    assert(AirStaticStandoff.randomJitterPx(() => 1.0) == 2.0 * 32.0)
  }
}
