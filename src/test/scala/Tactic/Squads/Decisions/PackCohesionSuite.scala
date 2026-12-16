package Tactic.Squads.Decisions

import Mathematics.Points.Pixel
import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit

class PackCohesionSuite extends AnyFunSuite {

  test("the rally anchor is the fighting front, the centroid only when nobody fights") {
    // Owner order: hulls with a cooling gun are at the fight, so the
    // walk leads to their median instead of the centroid behind the
    // line. Upper middle on even counts, deterministic either way.
    assert(PackCohesion.medianPixel(Seq(Pixel(0, 0))) == Pixel(0, 0))
    assert(PackCohesion.medianPixel(Seq(Pixel(0, 0), Pixel(320, 0), Pixel(160, 320))) == Pixel(160, 0))
    assert(PackCohesion.medianPixel(Seq(Pixel(0, 0), Pixel(100, 200), Pixel(200, 0), Pixel(300, 400))) == Pixel(200, 200))
    // No pixels, no median: the anchor owns the empty side instead.
    intercept[IllegalArgumentException] { PackCohesion.medianPixel(Seq.empty) }
  }

  test("a hull past five tiles of the anchor walks it, company or not") {
    // Owner order (the squad never splits): past five tiles of the
    // fighting-front anchor any warrior walks it - a detached pair is
    // still detached, so no company veto outranks this row.
    assert(PackCohesion.supremeCentroidTiles == 5.0)
    assert(PackCohesion.row(retreating = false, 5.01, 0.0).contains("supreme-centroid"))
    assert(PackCohesion.row(retreating = false, 30.0, 0.0).contains("supreme-centroid"))
    assert(PackCohesion.row(retreating = false, 5.0, 0.0).isEmpty)
    assert(PackCohesion.row(retreating = false, 0.0, 0.0).isEmpty)
    assert(PackCohesion.row(retreating = true, 30.0, 9.0).isEmpty)
  }

  test("a hull with no squadmate inside a tile and a half walks the anchor") {
    // Owner order (the squad never splits): with no mate inside a tile
    // and a half the hull walks the anchor, however close to it - the
    // duel there would be fought alone.
    assert(PackCohesion.supremeMateTiles == 1.5)
    assert(PackCohesion.row(retreating = false, 0.0, 1.51).contains("supreme-mate"))
    assert(PackCohesion.row(retreating = false, 4.0, 9.0).contains("supreme-mate"))
    assert(PackCohesion.row(retreating = false, 0.0, 1.5).isEmpty)
    assert(PackCohesion.row(retreating = false, 5.0, 1.5).isEmpty)
    assert(PackCohesion.row(retreating = true, 0.0, 9.0).isEmpty)
  }

  test("rows read in table order, centroid first") {
    // A far lonely hull names the centroid row: one destination, the
    // name tells which rule owned the frame.
    assert(PackCohesion.row(retreating = false, 30.0, 9.0).contains("supreme-centroid"))
    assert(PackCohesion.shouldRejoin(retreating = false, 30.0, 9.0))
    assert( ! PackCohesion.shouldRejoin(retreating = false, 1.0, 1.0))
  }

  test("company counts read one loop with one convention") {
    // The hull counts as its own closest company: the callers read the
    // nearest mate off the same loop, so no caller drifts into its own
    // radius or membership.
    TestKit.seedWorld()
    val a = TestKit.friendly(UnitType.Protoss_Zealot, 1, x = 0, y = 0)
    val b = TestKit.friendly(UnitType.Protoss_Zealot, 2, x = 32, y = 0)
    val c = TestKit.friendly(UnitType.Protoss_Zealot, 3, x = 320, y = 0)
    assert(PackCohesion.countNear(a, Seq(a, b, c), 1.0) == 2)
    assert(PackCohesion.countNear(a, Seq(a, b, c), 0.5) == 1)
    assert(PackCohesion.countNear(a, Seq(b, c), 1.0) == 1)
    assert(PackCohesion.countNear(a, Seq(c), 1.0) == 0)
  }

  test("the walk holds past the entry edge and releases at home") {
    // Rule 11: one latch for both phases - a hull breathing on an entry
    // edge walks through instead of trading the walk every other frame.
    // The five-tile entry with a tile-and-a-half release is the Stardust
    // hysteresis shape (480 in, 600 out): no flicker on the boundary.
    assert(PackCohesion.rejoinArriveTiles == 1.5)
    val id = 77001
    assert(PackCohesion.holdRejoin(id, retreating = false, 5.01, 0.0))
    assert(PackCohesion.holdRejoin(id, retreating = false, 4.9, 0.0))
    assert( ! PackCohesion.holdRejoin(id, retreating = false, 1.4, 0.0))
    assert( ! PackCohesion.holdRejoin(id, retreating = false, 0.0, 0.0))
    val mated = 77002
    assert(PackCohesion.holdRejoin(mated, retreating = false, 0.0, 1.51))
    assert(PackCohesion.holdRejoin(mated, retreating = false, 0.0, 9.0))
    assert( ! PackCohesion.holdRejoin(mated, retreating = false, 1.4, 0.0))
  }
}
