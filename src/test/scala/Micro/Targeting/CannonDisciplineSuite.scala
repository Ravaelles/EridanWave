package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class CannonDisciplineSuite extends AnyFunSuite {

  test("a dragoon leaves cannon reach, wounded hulls earlier") {
    // Owner order: inside 7.2 tiles plus the wound bonus the hull walks
    // out instead of planting volleys into an outranging gun.
    assert(CannonDiscipline.keepOffBaseTiles == 7.2)
    assert(CannonDiscipline.keepOffTiles(0.0) == 7.2)
    assert(CannonDiscipline.keepOffTiles(1.0) == 8.2)
    assert(CannonDiscipline.shouldLeave(cannonTiles = 7.2, wound01 = 0.0, advantaged = false))
    assert( ! CannonDiscipline.shouldLeave(cannonTiles = 7.3, wound01 = 0.0, advantaged = false))
    assert(CannonDiscipline.shouldLeave(cannonTiles = 8.2, wound01 = 1.0, advantaged = false))
    assert( ! CannonDiscipline.shouldLeave(cannonTiles = 8.3, wound01 = 1.0, advantaged = false))
  }

  test("an advantaged line grinds the cannon instead of leaving it") {
    // The same +50% owns the exception: a literal always-leave could
    // never kill a cannon at any odds, since the blade outranges
    // nothing it is told to chew.
    assert( ! CannonDiscipline.shouldLeave(cannonTiles = 0.0, wound01 = 1.0, advantaged = true))
  }

  test("cannons wait for +50%, free shots stay legal") {
    assert(CannonDiscipline.attackAdvantageScore == 150.0)
    assert(CannonDiscipline.advantaged(150.0))
    assert( ! CannonDiscipline.advantaged(149.9))
    assert(CannonDiscipline.mayPickCannon(isCannon = false, advantaged = false, inOurRange = false))
    assert( ! CannonDiscipline.mayPickCannon(isCannon = true, advantaged = false, inOurRange = false))
    assert(CannonDiscipline.mayPickCannon(isCannon = true, advantaged = true, inOurRange = false))
    assert(CannonDiscipline.mayPickCannon(isCannon = true, advantaged = false, inOurRange = true))
  }
}
