package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Formation.AdjustLineBack
import org.scalatest.funsuite.AnyFunSuite

class AdjustLineBackSuite extends AnyFunSuite {

  // All distances in tiles.

  test("exactly at tolerance holds the line, no flap") {
    assert(AdjustLineBack.fallbackTiles(ownTiles = 6.75, avgTiles = 7.0, toleranceTiles = 0.25) == 0.0)
  }

  test("the step lands exactly on average-minus-tolerance") {
    assert(math.abs(AdjustLineBack.fallbackTiles(ownTiles = 4.5, avgTiles = 7.0) - 2.3) < 1e-9)
    assert(AdjustLineBack.fallbackTiles(ownTiles = 7.0, avgTiles = 7.0) == 0.0)
    assert(AdjustLineBack.fallbackTiles(ownTiles = 9.0, avgTiles = 7.0) == 0.0)
  }

  test("custom tolerance still computes the fallback") {
    assert(AdjustLineBack.fallbackTiles(ownTiles = 4.0, avgTiles = 7.0, toleranceTiles = 1.0) == 2.0)
  }

  test("an ahead hull yields its share of the lead, never more") {
    // Owner order (15Drag_v_16Drag): only a hull over half a tile
    // ahead of the average yields - posing inside half a tile is the
    // line breathing, not a donation. The fallback yields eighty-five
    // percent of the lead and keeps fifteen, so the line never grows
    // the average gap by falling back - small leads clear in one step,
    // huge ones decay geometrically instead of moonwalking.
    assert(AdjustLineBack.vanguardGateTiles == 0.5)
    assert(AdjustLineBack.vanguardFallbackRatio == 0.85)
    assert(AdjustLineBack.toleranceTiles == 0.2)
    // No gate inside: the seam and the verdict branch on it, this
    // only paces the step back.
    assert(math.abs(AdjustLineBack.yieldStep(ownTiles = 4.9, avgTiles = 5.0) + 0.085) < 1e-9)
    assert(math.abs(AdjustLineBack.yieldStep(ownTiles = 4.4, avgTiles = 5.0) + 0.51) < 1e-9)
    assert(math.abs(AdjustLineBack.yieldStep(ownTiles = 3.0, avgTiles = 5.0) + 1.7) < 1e-9)
    // Clamped: an unguarded call never steps forward - the callers
    // guard via appliesYield, the kernel refuses anyway.
    assert(AdjustLineBack.yieldStep(ownTiles = 5.5, avgTiles = 5.0) == 0.0)
    assert(AdjustLineBack.yieldStep(ownTiles = 5.0, avgTiles = 5.0) == 0.0)
  }
}
