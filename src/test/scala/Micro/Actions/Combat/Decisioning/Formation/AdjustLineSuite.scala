package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Formation.AdjustLine
import org.scalatest.funsuite.AnyFunSuite

class AdjustLineSuite extends AnyFunSuite {

  // All distances in tiles.

  test("a hull ahead past tolerance yields, one inside holds") {
    assert(AdjustLine.shouldYield(ownTiles = 4.5, avgTiles = 7.0))
    assert( ! AdjustLine.shouldYield(ownTiles = 6.9, avgTiles = 7.0))
    assert( ! AdjustLine.shouldYield(ownTiles = 7.0, avgTiles = 7.0))
    assert( ! AdjustLine.shouldYield(ownTiles = 9.0, avgTiles = 7.0))
  }

  test("exactly at tolerance holds the line, no flap") {
    assert( ! AdjustLine.shouldYield(ownTiles = 6.75, avgTiles = 7.0, toleranceTiles = 0.25))
    assert(AdjustLine.fallbackTiles(ownTiles = 6.75, avgTiles = 7.0, toleranceTiles = 0.25) == 0.0)
  }

  test("the anchor binds the line to twenty tiles, past it the march owns the walk") {
    assert(AdjustLine.anchorTiles == 20.0)
    assert(AdjustLine.inAnchorReach(16.3))
    assert(AdjustLine.inAnchorReach(20.0))
    assert( ! AdjustLine.inAnchorReach(20.1))
  }

  test("the step lands exactly on average-minus-tolerance") {
    assert(math.abs(AdjustLine.fallbackTiles(ownTiles = 4.5, avgTiles = 7.0) - 2.3) < 1e-9)
    assert(AdjustLine.fallbackTiles(ownTiles = 7.0, avgTiles = 7.0) == 0.0)
    assert(AdjustLine.fallbackTiles(ownTiles = 9.0, avgTiles = 7.0) == 0.0)
  }

  test("custom tolerance still favors holding") {
    assert(AdjustLine.shouldYield(ownTiles = 4.5, avgTiles = 7.0, toleranceTiles = 3.0) == false)
    assert(AdjustLine.fallbackTiles(ownTiles = 4.0, avgTiles = 7.0, toleranceTiles = 1.0) == 2.0)
  }
}
