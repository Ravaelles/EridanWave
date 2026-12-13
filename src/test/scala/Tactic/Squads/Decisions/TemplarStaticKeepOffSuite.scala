package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class TemplarStaticKeepOffSuite extends AnyFunSuite {

  test("a High Templar never closes inside seven and a half tiles of a ground-hitting static") {
    // Owner order: an HT that walks into static range dies - the escort
    // anchor and the spearhead push both bend out, the committed cast
    // keeps its pixel (the cast owns that frame, not this rule).
    assert(TemplarStaticKeepOff.insideKeepOut(distTiles = 7.49))
    assert( ! TemplarStaticKeepOff.insideKeepOut(distTiles = 7.5))
    assert( ! TemplarStaticKeepOff.insideKeepOut(distTiles = 20.0))
  }

  test("the push-out lands past the release band on the away ray") {
    // Rule 10: the owner names 7.5, the release completes the band at
    // 8.5 - a destination inside the keep-out slides out along the ray
    // away from the gun and stays out instead of flapping on the edge.
    val pushed = TemplarStaticKeepOff.pushOut(destX = 7.0, destY = 0.0, gunX = 0.0, gunY = 0.0)
    assert(math.abs(math.hypot(pushed._1, pushed._2) - TemplarStaticKeepOff.releaseTiles) < 1e-9)
    assert(pushed._1 > 0.0)
    val kept = TemplarStaticKeepOff.pushOut(destX = 10.0, destY = 0.0, gunX = 0.0, gunY = 0.0)
    assert(kept == ((10.0, 0.0)))
  }
}
