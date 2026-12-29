package Micro.Formation

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class FormationStandardSuite extends AnyFunSuite {

  test("the enemy anchor is the mean of all warriors inside twenty tiles") {
    assert(FormationStandard.enemyAnchorRadiusPx == 20.0 * 32)
    val centroid = Pixel(0, 0)
    val radius = FormationStandard.enemyAnchorRadiusPx
    // beyond twenty tiles nobody counts
    assert(FormationStandard.meanWithin(centroid, Seq(Pixel(650, 0)), radiusPx = radius).isEmpty)
    assert(FormationStandard.meanWithin(centroid, Seq.empty, radiusPx = radius).isEmpty)
    // inside: mean of ALL of them, not just the five nearest -
    // seven hulls must average to the pack centroid, not a flank subset
    val foes = Seq(Pixel(100, 0), Pixel(200, 0), Pixel(300, 0), Pixel(400, 0), Pixel(500, 0), Pixel(600, 0), Pixel(0, 600))
    val mean = FormationStandard.meanWithin(centroid, foes, radiusPx = radius).get
    assert(mean == Pixel(300, 85)) // x: 2100/7, y: 600/7 truncated by Pixel division
    // a single hull inside the radius is its own centroid (first-formation case)
    assert(FormationStandard.meanWithin(centroid, Seq(Pixel(320, 160)), radiusPx = radius).contains(Pixel(320, 160)))
  }

  test("apex anchor priority: enemy mean, else nearest target, else scouted origin (owner order 2026-12-28)") {
    val mean = Pixel(640, 100)
    val target = Pixel(500, 0)
    val origin = Pixel(900, 300)
    assert(FormationStandard.apexAnchorPixel(Some(mean), Some(target), origin) == mean)
    assert(FormationStandard.apexAnchorPixel(None, Some(target), origin) == target)
    assert(FormationStandard.apexAnchorPixel(None, None, origin) == origin)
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
