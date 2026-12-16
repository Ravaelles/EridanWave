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

  test("a small-army blade past two tiles walks, victim or not") {
    // Owner order (Crona scatter): at most six warriors out, a blade
    // past two tiles from the pack is lost - it rejoins instead of
    // dueling alone, even with a target in reach.
    assert(PackCohesion.earlyArmyUnits == 6)
    assert(PackCohesion.zealotStickTiles == 2.0)
    assert(PackCohesion.row(true, false, 3, 2.01, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("stick"))
    assert(PackCohesion.row(true, false, 6, 30.0, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("stick"))
    assert(PackCohesion.row(true, false, 0, 2.01, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("stick"))
    assert(PackCohesion.row(true, false, 3, 2.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 3, 0.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 7, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("lonely"))
    assert(PackCohesion.row(false, false, 3, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("lonely"))
    assert(PackCohesion.row(true, false, 3, 30.0, 0, retreating = true, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
  }

  test("a small-army gun past eight tiles recalls, company or not") {
    // Owner order (Crona scatter): the early gun line has no split to
    // hold - past eight from the centroid the gun recalls, mates or not.
    assert(PackCohesion.dragoonRecallTiles == 8.0)
    assert(PackCohesion.row(false, true, 3, 8.01, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("recall"))
    assert(PackCohesion.row(false, true, 6, 30.0, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("recall"))
    assert(PackCohesion.row(false, true, 3, 8.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(false, true, 7, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("lonely"))
    assert(PackCohesion.row(false, false, 3, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("lonely"))
    assert(PackCohesion.row(false, true, 3, 30.0, 0, retreating = true, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
  }

  test("a lonely warrior past eight with no company walks, army or not") {
    // The company row: past eight with fewer than two mates inside four
    // the hull walks whatever the census says - a split line trading
    // alone donates the ball.
    assert(PackCohesion.lonelyTiles == 8.0)
    assert(PackCohesion.lonelyMateTiles == 4.0)
    assert(PackCohesion.lonelyIncludingSelf == 2)
    assert(PackCohesion.row(false, false, 30, 8.01, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("lonely"))
    assert(PackCohesion.row(false, false, 30, 30.0, 1, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("lonely"))
    assert(PackCohesion.row(false, false, 30, 8.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(false, false, 30, 30.0, 2, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 3, 4, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(false, false, 30, 0.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(false, false, 30, 30.0, 0, retreating = true, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
  }

  test("a blade past one tile from its blades in a real ball walks") {
    // Owner order (Steamhammer scatter): with more than three zealots
    // out no blade drifts further than a tile from another blade - the
    // ball never trickles alone, dragoon company or not. Ladder only:
    // UMS lines drill at slot spacing the leash would mistake for
    // scatter. A blade the ball surrounds is home, however far its
    // nearest blade stands.
    assert(PackCohesion.chainZealots == 3)
    assert(PackCohesion.chainMateTiles == 1.0)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 4, 1.01, ladderOnly = true, 0, 5, matesNear15 = 1).contains("chain"))
    assert(PackCohesion.row(true, false, 30, 30.0, 5, retreating = false, 5, 9.0, ladderOnly = true, 0, 5, matesNear15 = 1).contains("chain"))
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 3, 1.01, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 4, 1.0, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 4, 1.01, ladderOnly = false, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 1.0, 5, retreating = false, 4, 1.01, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(false, false, 30, 6.0, 5, retreating = false, 4, 1.01, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = true, 4, 1.01, ladderOnly = true, 0, 5, matesNear15 = 1).isEmpty)
  }

  test("a blade losing its own brawl past five from blades and pack walks") {
    // Owner order (Steamhammer grind): a zealot outnumbered in its own
    // brawl and past five tiles from another blade and the centroid
    // rejoins instead of donating the surround - even counts the small
    // detachments the census rows never see, and never yanks a won
    // one-on-one. Dragoon company does not cover a blade.
    assert(PackCohesion.brawlTiles == 5.0)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1).contains("overmatched"))
    assert(PackCohesion.row(true, false, 30, 30.0, 5, retreating = false, 1, 30.0, ladderOnly = true, 4, 1, matesNear15 = 1).contains("overmatched"))
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 4, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1).contains("chain"))
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 1, 1, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 2, 2, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 2, 4.0, ladderOnly = true, 3, 1, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 4.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = false, 3, 1, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(false, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1).isEmpty)
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = true, 2, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1).isEmpty)
  }

  test("close company vetoes every walk, pair or pack") {
    // Owner order (Steamhammer nagging recall): a buddy inside a tile
    // and a half means the hull is not alone - no row fires, whatever
    // the centroid, the census or the duel says. The count includes the
    // hull itself, so two means a pair fighting together.
    assert(PackCohesion.companyTiles == 1.5)
    assert(PackCohesion.companyIncludingSelf == 2)
    assert(PackCohesion.row(true, false, 3, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 2).isEmpty)
    assert(PackCohesion.row(true, false, 3, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 4, 1, matesNear15 = 3).isEmpty)
    assert(PackCohesion.row(true, false, 3, 30.0, 0, retreating = false, 4, 1.01, ladderOnly = true, 3, 1, matesNear15 = 2).isEmpty)
    assert(PackCohesion.row(false, false, 30, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("lonely"))
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1).contains("overmatched"))
  }

  test("rows read in table order, first claim names the walk") {
    // A small-army lonely blade is a stick first: the rows converge on
    // one destination, the name tells which rule owned the frame. The
    // chain and the overmatched name only what the older rows miss, so
    // the trace proves the new rules on ladder.
    assert(PackCohesion.row(true, false, 3, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1).contains("stick"))
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 4, 1.01, ladderOnly = true, 0, 5, matesNear15 = 1).contains("chain"))
    assert(PackCohesion.row(true, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1).contains("overmatched"))
    assert(PackCohesion.shouldRejoin(true, false, 3, 30.0, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
    assert( ! PackCohesion.shouldRejoin(true, false, 3, 1.0, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
  }

  test("company counts read one loop with one convention") {
    // The hull counts as its own closest company: lonely means nobody
    // ELSE is near, overmatched counts its own gun in the duel. One
    // loop for company, brawl and foe reads alike, so no caller drifts
    // into its own radius or membership.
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
    assert(PackCohesion.rejoinArriveTiles == 1.5)
    val id = 77001
    assert(PackCohesion.holdRejoin(id, true, false, 3, 2.01, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
    assert(PackCohesion.holdRejoin(id, true, false, 3, 1.9, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
    assert( ! PackCohesion.holdRejoin(id, true, false, 3, 1.4, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
    assert( ! PackCohesion.holdRejoin(id, true, false, 3, 0.0, 5, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
    val lonely = 77002
    assert(PackCohesion.holdRejoin(lonely, false, false, 30, 8.01, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
    assert(PackCohesion.holdRejoin(lonely, false, false, 30, 7.9, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
    assert( ! PackCohesion.holdRejoin(lonely, false, false, 30, 1.4, 0, retreating = false, 0, Double.PositiveInfinity, ladderOnly = true, 0, 5, matesNear15 = 1))
    val chained = 77003
    assert(PackCohesion.holdRejoin(chained, true, false, 30, 10.0, 5, retreating = false, 4, 1.1, ladderOnly = true, 0, 5, matesNear15 = 1))
    assert(PackCohesion.holdRejoin(chained, true, false, 30, 10.0, 5, retreating = false, 4, 0.9, ladderOnly = true, 0, 5, matesNear15 = 1))
    assert( ! PackCohesion.holdRejoin(chained, true, false, 30, 1.4, 5, retreating = false, 4, 0.4, ladderOnly = true, 0, 5, matesNear15 = 1))
    val overmatched = 77004
    assert(PackCohesion.holdRejoin(overmatched, true, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1))
    assert(PackCohesion.holdRejoin(overmatched, true, false, 30, 6.0, 5, retreating = false, 2, 6.0, ladderOnly = true, 0, 1, matesNear15 = 1))
    assert( ! PackCohesion.holdRejoin(overmatched, true, false, 30, 1.4, 5, retreating = false, 2, 6.0, ladderOnly = true, 3, 1, matesNear15 = 1))
    val companied = 77005
    assert( ! PackCohesion.holdRejoin(companied, true, false, 3, 30.0, 0, retreating = false, 4, 9.0, ladderOnly = true, 0, 5, matesNear15 = 2))
    assert(PackCohesion.holdRejoin(companied, true, false, 3, 30.0, 0, retreating = false, 4, 9.0, ladderOnly = true, 0, 5, matesNear15 = 1))
  }
}
