package Micro.Formation

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class FormationStandardSuite extends AnyFunSuite {

  test("tiered median anchor: five nearest enemies, first containing tier, median beats the outlier (owner order 2026-12-29)") {
    val origin = Pixel(0, 0)
    // nobody inside fifteen tiles: no anchor
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(600, 0))).isEmpty)
    assert(FormationStandard.tieredAnchorPixel(origin, Seq.empty).isEmpty)
    // tier 8: one close enemy is its own anchor, far ones ignored
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(200, 0), Pixel(1000, 0))).contains(Pixel(200, 0)))
    // tier 12 when 8 is empty
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(300, 0), Pixel(350, 0), Pixel(2000, 0))).contains(Pixel(350, 0)))
    // tier 15 median of the nearest five (upper median per axis)
    val five = Seq(Pixel(400, 0), Pixel(420, 10), Pixel(440, -10), Pixel(460, 5), Pixel(470, -5), Pixel(2000, 0))
    assert(FormationStandard.tieredAnchorPixel(origin, five).contains(Pixel(440, 0)))
    // one outlier hull cannot drag the anchor: median ignores it
    val withOutlier = Seq(Pixel(400, 0), Pixel(410, 0), Pixel(420, 0), Pixel(430, 0), Pixel(440, 900))
    assert(FormationStandard.tieredAnchorPixel(origin, withOutlier).contains(Pixel(420, 0)))
    // median pixel: component-wise, upper middle on even counts
    assert(FormationStandard.medianPixel(Seq(Pixel(0, 0), Pixel(100, 50)), Pixel(0, 0)) == Pixel(100, 50))
    assert(FormationStandard.medianPixel(Seq(Pixel(10, 30), Pixel(20, 10), Pixel(30, 20)), Pixel(0, 0)) == Pixel(20, 20))
    // empty group (frame-0 formations): fallback, never a crash
    assert(FormationStandard.medianPixel(Seq.empty, Pixel(7, 9)) == Pixel(7, 9))
    // tier boundaries are inclusive pixels (review fix): exactly
    // 8/12/15 tiles counts in that tier, one pixel past does not
    assert(FormationStandard.anchorTierTiles == Seq(8.0, 12.0, 15.0))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(256, 0))).contains(Pixel(256, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(257, 0), Pixel(300, 0))).contains(Pixel(300, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(384, 0))).contains(Pixel(384, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(385, 0))).contains(Pixel(385, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(480, 0))).contains(Pixel(480, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(481, 0))).isEmpty)
  }

  test("slot advance is capped at a quarter tile per 24 frames while the fight is even and the squad is large (owner order 2026-12-29)") {
    // 15Drag_v_16Drag: slots recede at pack march speed, so hulls
    // never sit on them at contact. The cap slows the apex (and
    // with it the slot carpet) to a defined creep while the
    // medoid's local fight reads even-or-worse and the squad is
    // a real pack; a crushing eval (>1.5) marches uncapped.
    assert(FormationStandard.slotAdvanceCappedApplies(medoidCombatEval = 1.5, squadSize = 10))
    assert(FormationStandard.slotAdvanceCappedApplies(medoidCombatEval = 0.5, squadSize = 25))
    assert( ! FormationStandard.slotAdvanceCappedApplies(medoidCombatEval = 1.51, squadSize = 10))
    assert( ! FormationStandard.slotAdvanceCappedApplies(medoidCombatEval = 1.0, squadSize = 9))
    assert(FormationStandard.slotAdvanceCapTilesPer24 == 0.25)
    // advance budget accrues with elapsed frames: 24f buys 8px,
    // 240f buys 80px, inside budget the computed apex stands
    assert(FormationStandard.cappedApexAdvance(Pixel(0, 0), Pixel(320, 0), elapsedFrames = 24, capTilesPer24 = 0.25) == Pixel(8, 0))
    assert(FormationStandard.cappedApexAdvance(Pixel(0, 0), Pixel(320, 0), elapsedFrames = 240, capTilesPer24 = 0.25) == Pixel(80, 0))
    assert(FormationStandard.cappedApexAdvance(Pixel(0, 0), Pixel(7, 0), elapsedFrames = 24, capTilesPer24 = 0.25) == Pixel(7, 0))
    assert(FormationStandard.cappedApexAdvance(Pixel(100, 100), Pixel(100, 100), elapsedFrames = 0, capTilesPer24 = 0.25) == Pixel(100, 100))
  }

  test("the apex only advances toward the enemy once 85% of the squad sits on its slots (owner order 2026-12-29)") {
    // Slots must stop jumping forward: hulls sit on slots first
    // (within half a tile), THEN the carpet moves - angle
    // refreshes (lateral apex motion) stay free throughout.
    assert(FormationStandard.slotGateDressedFraction == 0.85)
    assert(FormationStandard.slotGateDressedTiles == 0.5)
    assert(FormationStandard.slotGateMinSquadSize == 3)
    assert(FormationStandard.slotGateAllowsAdvance(dressedFraction = 0.85, squadSize = 10))
    assert( ! FormationStandard.slotGateAllowsAdvance(dressedFraction = 0.84, squadSize = 10))
    assert(FormationStandard.slotGateAllowsAdvance(dressedFraction = 0.0, squadSize = 2))
    // forward component removed, lateral preserved (centroid west, forward = +x)
    assert(FormationStandard.gatedApexAdvance(
      previous = Some(Pixel(0, 0)), computed = Pixel(100, 30), centroid = Pixel(-100, 0),
      dressedFraction = 0.5, squadSize = 10) == Pixel(0, 30))
    // backward/lateral-only moves pass untouched
    assert(FormationStandard.gatedApexAdvance(
      previous = Some(Pixel(0, 0)), computed = Pixel(-50, 30), centroid = Pixel(-100, 0),
      dressedFraction = 0.5, squadSize = 10) == Pixel(-50, 30))
    // dressed pack or small squad: computed apex stands
    assert(FormationStandard.gatedApexAdvance(
      previous = Some(Pixel(0, 0)), computed = Pixel(100, 30), centroid = Pixel(-100, 0),
      dressedFraction = 0.9, squadSize = 10) == Pixel(100, 30))
    assert(FormationStandard.gatedApexAdvance(
      previous = Some(Pixel(0, 0)), computed = Pixel(100, 30), centroid = Pixel(-100, 0),
      dressedFraction = 0.0, squadSize = 2) == Pixel(100, 30))
    assert(FormationStandard.gatedApexAdvance(
      previous = None, computed = Pixel(100, 30), centroid = Pixel(-100, 0),
      dressedFraction = 0.0, squadSize = 10) == Pixel(100, 30))
  }

  test("slot rect overlap: exclusive far edges, floor-divided negatives, early hit") {
    // Rect [0,64)x[0,32) covers tiles (0,0),(1,0) only - a blocked
    // tile at x=2 (past the exclusive edge) does not count.
    assert( ! FormationStandard.rectBlocked(0, 64, 0, 32, (tx, ty) => tx == 2 && ty == 0))
    assert(FormationStandard.rectBlocked(0, 64, 0, 32, (tx, ty) => tx == 1 && ty == 0))
    assert(FormationStandard.rectBlocked(0, 64, 0, 32, (tx, ty) => tx == 0 && ty == 0))
    // single-tile rect in the middle of a tile
    assert(FormationStandard.rectBlocked(40, 48, 40, 48, (tx, ty) => tx == 1 && ty == 1))
    assert( ! FormationStandard.rectBlocked(40, 48, 40, 48, (tx, ty) => tx == 0 && ty == 0))
    // negative coords floor into their true tile (-1), not toward zero
    assert(FormationStandard.rectBlocked(-10, 10, 0, 32, (tx, ty) => tx == -1 && ty == 0))
    // empty rect never blocks
    assert( ! FormationStandard.rectBlocked(64, 64, 0, 32, (_, _) => true))
  }

  test("the apex sits at the exact radius on the anchor-to-pack bearing") {
    assert(FormationStandard.apexPointAtRadius(Pixel(0, 0), Pixel(320, 0), radiusPx = 320.0) == Pixel(320, 0))
    assert(FormationStandard.apexPointAtRadius(Pixel(320, 0), Pixel(0, 0), radiusPx = 320.0) == Pixel(0, 0))
    assert(FormationStandard.apexPointAtRadius(Pixel(0, 320), Pixel(0, 0), radiusPx = 320.0) == Pixel(0, 0))
    val diagonal = FormationStandard.apexPointAtRadius(Pixel(0, 0), Pixel(300, 400), radiusPx = 500.0)
    // fastAtan2 is approximate: allow a few percent of radius
    assert(math.abs(diagonal.pixelDistance(Pixel(0, 0)) - 500.0) < 25.0)
    assert(diagonal.x > 0 && diagonal.y > 0)
  }
}
