package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Formation.AdjustLine
import org.scalatest.funsuite.AnyFunSuite

class AdjustLineSuite extends AnyFunSuite {

  // All distances in tiles.

  test("an outnumbering pack holds its line: +40% with 80hp never yields") {
    assert(AdjustLine.holdsOutnumbered(usSkim = 140.0, foeSkim = 100.0, totalHp = 80))
    assert(AdjustLine.holdsOutnumbered(usSkim = 200.0, foeSkim = 100.0, totalHp = 180))
    assert(AdjustLine.holdsOutnumbered(usSkim = 0.0, foeSkim = 0.0, totalHp = 80))
    assert( ! AdjustLine.holdsOutnumbered(usSkim = 139.9, foeSkim = 100.0, totalHp = 180))
    assert( ! AdjustLine.holdsOutnumbered(usSkim = 140.0, foeSkim = 100.0, totalHp = 79))
    assert( ! AdjustLine.holdsOutnumbered(usSkim = 100.0, foeSkim = 100.0, totalHp = 180))
  }

  test("exactly at tolerance holds the line, no flap") {
    assert(AdjustLine.fallbackTiles(ownTiles = 6.75, avgTiles = 7.0, toleranceTiles = 0.25) == 0.0)
  }

  test("the anchor binds the line to twenty tiles, past it the march owns the walk") {
    assert(AdjustLine.anchorTiles == 20.0)
    assert(AdjustLine.inAnchorReach(16.3))
    assert(AdjustLine.inAnchorReach(20.0))
    assert( ! AdjustLine.inAnchorReach(20.1))
  }

  test("outranging is strictly greater - equal guns still dress") {
    assert(AdjustLine.outranges(ownRangePx = 129.0, foeRangePx = 128.0))
    assert( ! AdjustLine.outranges(ownRangePx = 128.0, foeRangePx = 128.0))
    assert( ! AdjustLine.outranges(ownRangePx = 96.0, foeRangePx = 128.0))
  }

  test("a hull that outguns its duel by half plants instead of yielding") {
    assert(AdjustLine.winMargin == 1.5)
    // Dragoon-ish: 180hp at 20dmg/30f vs 80hp at 10dmg/30f bills 40 for 180 - plants.
    assert(AdjustLine.standsWinning(myHp = 180.0, foeHp = 80.0, myDps = 20.0 / 30, foeDps = 10.0 / 30))
    // An even duel bills exactly the hull - yields.
    assert( ! AdjustLine.standsWinning(myHp = 80.0, foeHp = 80.0, myDps = 10.0 / 30, foeDps = 10.0 / 30))
    // A losing hull never plants.
    assert( ! AdjustLine.standsWinning(myHp = 40.0, foeHp = 80.0, myDps = 10.0 / 30, foeDps = 10.0 / 30))
    // A gun that cannot hurt the foe never plants, whatever the margin.
    assert( ! AdjustLine.standsWinning(myHp = 180.0, foeHp = 80.0, myDps = 0.0, foeDps = 10.0 / 30))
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

  test("positioning never owns a fighting frame, no exceptions") {
    // Owner order (architectural ban): the fallback dresses a forming
    // line, never a fighting one - while any mate fights, the duel
    // owns every frame and the feet never step, whatever the lead.
    assert(AdjustLine.ownsFormingFrame(drilling = true, packFighting = false))
    assert( ! AdjustLine.ownsFormingFrame(drilling = true, packFighting = true))
    assert( ! AdjustLine.ownsFormingFrame(drilling = false, packFighting = false))
    assert( ! AdjustLine.ownsFormingFrame(drilling = false, packFighting = true))
  }

  test("a lone hull rallies to the pack instead of dressing: safe past range-plus-six, alone past two") {
    // Owner order: AdjustLine never poses for nobody - with no foe
    // able to attack inside six tiles past its own range and no
    // friendly combat unit inside two tiles, the hull walks to the
    // nearest mate instead of dressing the line.
    assert(AdjustLine.threatMarginTiles == 6.0)
    assert(AdjustLine.loneMateTiles == 2.0)
    // A foe at exactly range-plus-six still binds; past it the hull is safe.
    assert(AdjustLine.threatensWithMargin(gapTiles = 10.0, foeRangeTiles = 4.0))
    assert( ! AdjustLine.threatensWithMargin(gapTiles = 10.1, foeRangeTiles = 4.0))
    assert(AdjustLine.threatensWithMargin(gapTiles = 6.0, foeRangeTiles = 0.0))
    assert( ! AdjustLine.threatensWithMargin(gapTiles = 6.1, foeRangeTiles = 0.0))
    // A mate at two tiles keeps the dress; past two the hull rallies.
    assert( ! AdjustLine.alonePastMates(nearestMateTiles = 2.0))
    assert(AdjustLine.alonePastMates(nearestMateTiles = 2.1))
    // The verdict needs both: safe and alone rallies, either held dresses.
    assert(AdjustLine.ralliesToPack(safe = true, nearestMateTiles = 2.1))
    assert( ! AdjustLine.ralliesToPack(safe = true, nearestMateTiles = 2.0))
    assert( ! AdjustLine.ralliesToPack(safe = false, nearestMateTiles = 5.0))
  }
}
