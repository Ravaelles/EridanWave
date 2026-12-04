package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Formation.AdjustLine
import org.scalatest.funsuite.AnyFunSuite

class AdjustLineSuite extends AnyFunSuite {

  // All distances in tiles.

  test("exactly at tolerance holds the line, no flap") {
    assert(AdjustLine.fallbackTiles(ownTiles = 6.75, avgTiles = 7.0, toleranceTiles = 0.25) == 0.0)
  }

  test("the step lands exactly on average-minus-tolerance") {
    assert(math.abs(AdjustLine.fallbackTiles(ownTiles = 4.5, avgTiles = 7.0) - 2.3) < 1e-9)
    assert(AdjustLine.fallbackTiles(ownTiles = 7.0, avgTiles = 7.0) == 0.0)
    assert(AdjustLine.fallbackTiles(ownTiles = 9.0, avgTiles = 7.0) == 0.0)
  }

  test("custom tolerance still computes the fallback") {
    assert(AdjustLine.fallbackTiles(ownTiles = 4.0, avgTiles = 7.0, toleranceTiles = 1.0) == 2.0)
  }

  test("the vanguard step forms a crescent, never a blob") {
    // Owner order (15Drag_v_16Drag): only a hull over half a tile
    // ahead of the average yields - posing inside half a tile is the
    // line breathing, not a donation. The fallback yields eighty-five
    // percent of the lead and keeps fifteen, so the line never grows
    // the average gap by falling back - one step clears small leads,
    // huge ones decay geometrically instead of moonwalking.
    assert(AdjustLine.vanguardGateTiles == 0.5)
    assert(AdjustLine.vanguardFallbackRatio == 0.85)
    assert(AdjustLine.vanguardForwardTiles == 0.1)
    assert(math.abs(AdjustLine.vanguardStep(ownTiles = 4.9, avgTiles = 5.0) - 0.0) < 1e-9)
    assert(AdjustLine.vanguardStep(ownTiles = 5.0, avgTiles = 5.0) == 0.1)
    assert(math.abs(AdjustLine.vanguardStep(ownTiles = 4.4, avgTiles = 5.0) + 0.51) < 1e-9)
    assert(math.abs(AdjustLine.vanguardStep(ownTiles = 3.0, avgTiles = 5.0) + 1.7) < 1e-9)
    assert(AdjustLine.vanguardStep(ownTiles = 5.5, avgTiles = 5.0) == 0.6)
    assert(AdjustLine.vanguardStep(ownTiles = 6.0, avgTiles = 5.0) == 1.1)
  }
}
