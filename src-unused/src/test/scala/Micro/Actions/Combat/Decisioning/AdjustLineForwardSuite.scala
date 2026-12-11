package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Formation.AdjustLineForward
import org.scalatest.funsuite.AnyFunSuite

class AdjustLineForwardSuite extends AnyFunSuite {

  // All distances in tiles.

  test("a hull walking up to the line overshoots its excess by a tenth") {
    // Owner order (15Drag_v_16Drag): the line breathes instead of
    // sticking a tile out - behind hulls walk forward their excess
    // plus the nudge.
    assert(AdjustLineForward.vanguardForwardTiles == 0.1)
    assert(AdjustLineForward.advanceStep(ownTiles = 5.0, avgTiles = 5.0) == 0.1)
    assert(AdjustLineForward.advanceStep(ownTiles = 5.5, avgTiles = 5.0) == 0.6)
    assert(AdjustLineForward.advanceStep(ownTiles = 6.0, avgTiles = 5.0) == 1.1)
    // Clamped: an unguarded call never steps back - the callers guard
    // via appliesAdvance, the kernel refuses anyway (epsilon: the
    // nudge arithmetic leaves sub-pixel dust, never a real step).
    assert(math.abs(AdjustLineForward.advanceStep(ownTiles = 4.9, avgTiles = 5.0)) < 1e-9)
  }
}
