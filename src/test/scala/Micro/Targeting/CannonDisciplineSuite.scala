package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class CannonDisciplineSuite extends AnyFunSuite {

  test("wounded hulls keep farther out of cannon reach (owner order, BetaStar grind)") {
    // Keep-off floor 7.2t (cannon range 7 + margin); a fully
    // wounded hull adds a whole tile via WoundMargin(0,1).
    assert(CannonDiscipline.keepOffBaseTiles == 7.2)
    assert(math.abs(CannonDiscipline.keepOffTiles(wound01 = 0.0) - 7.2) < 1e-9)
    assert(math.abs(CannonDiscipline.keepOffTiles(wound01 = 0.5) - 7.7) < 1e-9)
    assert(math.abs(CannonDiscipline.keepOffTiles(wound01 = 1.0) - 8.2) < 1e-9)
    // wound outside [0,1] clamps through WoundMargin, never widens past the cap
    assert(math.abs(CannonDiscipline.keepOffTiles(wound01 = 2.0) - 8.2) < 1e-9)
    assert(math.abs(CannonDiscipline.keepOffTiles(wound01 = -1.0) - 7.2) < 1e-9)
  }

  test("inside the wound-scaled band a dragoon leaves unless advantaged at +50%") {
    def leave(cannonTiles: Double, wound01: Double, advantaged: Boolean): Boolean =
      CannonDiscipline.shouldLeave(cannonTiles, wound01, advantaged)
    // healthy hull at cannon-range edge: leave
    assert(leave(cannonTiles = 7.2, wound01 = 0.0, advantaged = false))
    assert( ! leave(cannonTiles = 7.21, wound01 = 0.0, advantaged = false))
    // half-wounded: 7.5 is inside the widened band, 7.71 outside
    assert(leave(cannonTiles = 7.5, wound01 = 0.5, advantaged = false))
    assert( ! leave(cannonTiles = 7.71, wound01 = 0.5, advantaged = false))
    // fully wounded at 8.2 still leaves; same spot healthy does not
    assert(leave(cannonTiles = 8.2, wound01 = 1.0, advantaged = false))
    assert( ! leave(cannonTiles = 8.2, wound01 = 0.0, advantaged = false))
    // advantaged lines grind instead of leaving, at any wound
    assert( ! leave(cannonTiles = 2.0, wound01 = 1.0, advantaged = true))
    assert( ! leave(cannonTiles = 7.2, wound01 = 0.0, advantaged = true))
  }

  test("the +50% advantage bar owns both the leave and the pick") {
    assert(CannonDiscipline.attackAdvantageScore == 150.0)
    assert(CannonDiscipline.advantaged(score = 150.0))
    assert(CannonDiscipline.advantaged(score = 300.0))
    assert( ! CannonDiscipline.advantaged(score = 149.9))
    assert( ! CannonDiscipline.advantaged(score = 100.0))
  }

  test("covered chase and cannon pick need the same +50%, free shots stay legal") {
    // Covered chase: dragoon-only, covered target, not advantaged.
    assert(CannonDiscipline.coveredChase(isDragoon = true, targetCovered = true, advantaged = false))
    assert( ! CannonDiscipline.coveredChase(isDragoon = true, targetCovered = true, advantaged = true))
    assert( ! CannonDiscipline.coveredChase(isDragoon = true, targetCovered = false, advantaged = false))
    assert( ! CannonDiscipline.coveredChase(isDragoon = false, targetCovered = true, advantaged = false))
    // Cannon pick: live cannon waits for +50% unless already in our range.
    assert( ! CannonDiscipline.mayPickCannon(isCannon = true, advantaged = false, inOurRange = false))
    assert(CannonDiscipline.mayPickCannon(isCannon = true, advantaged = true, inOurRange = false))
    assert(CannonDiscipline.mayPickCannon(isCannon = true, advantaged = false, inOurRange = true))
    assert(CannonDiscipline.mayPickCannon(isCannon = false, advantaged = false, inOurRange = false))
  }
}
