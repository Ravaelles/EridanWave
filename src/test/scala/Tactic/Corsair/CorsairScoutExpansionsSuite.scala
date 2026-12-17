package Tactic.Corsair

import org.scalatest.funsuite.AnyFunSuite

class CorsairScoutExpansionsSuite extends AnyFunSuite {

  private def cand(index: Int, dist: Double, defense: Boolean, stale: Int): CorsairScoutExpansions.Candidate =
    CorsairScoutExpansions.Candidate(index, dist, defense, stale)

  test("spore clearance is four tiles, measured to the nearest colony") {
    // Owner order: an Overlord hugged by a Spore Colony inside
    // four tiles is covered ground - the hunt stands down and
    // scouting owns the idle hull instead.
    assert(CorsairHuntKnownOverlords.sporeClearTiles == 4.0)
    assert( ! CorsairHuntKnownOverlords.sporeClear(3.99))
    assert(CorsairHuntKnownOverlords.sporeClear(4.0))
    assert(CorsairHuntKnownOverlords.sporeClear(12.0))
  }

  test("scout pick takes the nearest four bases, undefended and stale first") {
    assert(CorsairScoutExpansions.nearestBases == 4)
    val bases = Seq(
      cand(0, dist = 0.0, defense = true, stale = 9999),   // main
      cand(1, dist = 10.0, defense = true, stale = 9999),  // near, defended
      cand(2, dist = 20.0, defense = false, stale = 9999), // near, open
      cand(3, dist = 30.0, defense = false, stale = 9999), // near, open
      cand(4, dist = 40.0, defense = false, stale = 9999)) // fifth: outside the four
    assert(CorsairScoutExpansions.pickBase(bases).contains(2))
  }

  test("freshly scouted bases are skipped even when undefended and near") {
    val bases = Seq(
      cand(0, dist = 0.0, defense = false, stale = 10),
      cand(1, dist = 15.0, defense = false, stale = 9999))
    assert(CorsairScoutExpansions.pickBase(bases).contains(1))
    assert(CorsairScoutExpansions.pickBase(Seq(cand(0, 0.0, false, 10))).isEmpty)
  }

  test("retargeting needs arrival within eight tiles and a ten-second cooldown") {
    // Owner order (Steamhammer scout paralysis f7703-f7714): the
    // scout target changes only from a base actually reached, and
    // never twice inside ten seconds - mid-flight re-picks between
    // bases paralyzed the hull between two labels.
    assert(CorsairScoutExpansions.arrivalTiles == 8.0)
    assert(CorsairScoutExpansions.retargetFrames == 240)
  }

  test("the longest-unseen undefended base wins, defended only when nothing open is stale") {
    val bases = Seq(
      cand(0, dist = 5.0, defense = false, stale = 600),
      cand(1, dist = 25.0, defense = false, stale = 6000),
      cand(2, dist = 8.0, defense = true, stale = 9000))
    assert(CorsairScoutExpansions.pickBase(bases).contains(1))
    assert(CorsairScoutExpansions.pickBase(Seq(cand(7, 3.0, true, 9000))).contains(7))
  }
}
