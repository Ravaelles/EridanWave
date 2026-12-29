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

  test("the formation anchors at its spawn apex and never closes within thirteen tiles of the enemy (owner order 2026-12-29)") {
    // Owner intent: stand where we stand, only rotate the face
    // toward the enemy. The anchored apex is the FIRST computed
    // apex for the group; later computed apexes never move it.
    // The one motion allowed: the enemy anchor coming closer
    // than thirteen tiles pushes the anchored apex back out to
    // the thirteen-tile ring (constant standoff, never advance).
    // Standoff derives from OUR weapon reach (review fix): a
    // fixed 13 tiles from the enemy anchor put dragoon slots
    // outside their own 6-tile guns - hulls had to leave the
    // slots to fire at all (temp-log median gap 250px, exactly
    // standoff-minus-range). One tile inside our mean reach:
    // front enemy hulls are hittable from the slots.
    assert(FormationStandard.slotAnchorStandoffTiles(meanAttackerRangePx = 192.0) == 5.0)
    assert(FormationStandard.slotAnchorStandoffTiles(meanAttackerRangePx = 288.0) == 8.0)
    assert(FormationStandard.slotAnchorStandoffTiles(meanAttackerRangePx = 32.0) == 1.0)
    assert(FormationStandard.slotAnchorStandoffTiles(meanAttackerRangePx = 0.0) == 1.0)
    assert(FormationStandard.slotAnchorApplies(medoidCombatEval = 1.5, squadSize = 3))
    assert(FormationStandard.slotAnchorApplies(medoidCombatEval = 0.5, squadSize = 15))
    assert( ! FormationStandard.slotAnchorApplies(medoidCombatEval = 1.51, squadSize = 10))
    assert( ! FormationStandard.slotAnchorApplies(medoidCombatEval = 1.0, squadSize = 2))
    // no previous apex: computed stands (first anchoring)
    assert(FormationStandard.anchoredApexAdvance(
      previous = None, computed = Pixel(0, 0), enemyAnchor = None,
      centroid = Pixel(-100, 0), minDistTiles = 13.0) == Pixel(0, 0))
    // previous apex stands regardless of the computed one (no enemy anchor read)
    assert(FormationStandard.anchoredApexAdvance(
      previous = Some(Pixel(0, 0)), computed = Pixel(500, 50), enemyAnchor = None,
      centroid = Pixel(-100, 0), minDistTiles = 13.0) == Pixel(0, 0))
    // enemy anchor inside thirteen tiles pushes the anchored apex out to the ring
    assert(FormationStandard.anchoredApexAdvance(
      previous = Some(Pixel(0, 0)), computed = Pixel(500, 0), enemyAnchor = Some(Pixel(200, 0)),
      centroid = Pixel(-100, 0), minDistTiles = 13.0) == Pixel(-216, 0))
    // first anchoring already inside the ring: pushed out along anchor->computed
    assert(FormationStandard.anchoredApexAdvance(
      previous = None, computed = Pixel(300, 0), enemyAnchor = Some(Pixel(200, 0)),
      centroid = Pixel(-100, 0), minDistTiles = 13.0) == Pixel(616, 0))
    // outside the ring: anchored apex stands
    assert(FormationStandard.anchoredApexAdvance(
      previous = Some(Pixel(0, 0)), computed = Pixel(500, 0), enemyAnchor = Some(Pixel(-500, 0)),
      centroid = Pixel(-100, 0), minDistTiles = 13.0) == Pixel(0, 0))
  }

  test("frozen placements never move except rigid standoff translation (owner order 2026-12-29)") {
    // Previous placements persist by unit id; computed pixels
    // for surviving hulls are ignored. A dead hull's slot drops.
    // A fresh hull claims the nearest unused computed pixel.
    val prev = Map(1 -> Pixel(0, 0), 2 -> Pixel(100, 0))
    val computed = Map(1 -> Pixel(500, 50), 2 -> Pixel(600, 50), 3 -> Pixel(700, 50))
    assert(FormationStandard.mergeFrozenPlacements(prev, computed, deltaX = 0, deltaY = 0) ==
      Map(1 -> Pixel(0, 0), 2 -> Pixel(100, 0), 3 -> Pixel(700, 50)))
    // standoff pushback translates the whole frozen set rigidly
    assert(FormationStandard.mergeFrozenPlacements(prev, computed, deltaX = 10, deltaY = -5) ==
      Map(1 -> Pixel(10, -5), 2 -> Pixel(110, -5), 3 -> Pixel(700, 50)))
    // dead hulls leave the map
    assert(FormationStandard.mergeFrozenPlacements(prev, Map(1 -> Pixel(500, 50)), deltaX = 0, deltaY = 0) ==
      Map(1 -> Pixel(0, 0)))
    // fresh hull whose own computed pixel is taken claims the nearest free one
    assert(FormationStandard.mergeFrozenPlacements(
      Map(1 -> Pixel(0, 0)), Map(1 -> Pixel(100, 0), 2 -> Pixel(0, 0)), deltaX = 0, deltaY = 0) ==
      Map(1 -> Pixel(0, 0), 2 -> Pixel(100, 0)))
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
