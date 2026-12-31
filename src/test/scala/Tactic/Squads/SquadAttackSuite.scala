package Tactic.Squads

import org.scalatest.funsuite.AnyFunSuite

class SquadAttackSuite extends AnyFunSuite {

  test("a third or fourth base is a known enemy town hall past the natural metro (owner order 2026-12-31)") {
    def third(hasTownHall: Boolean = true, inMainMetro: Boolean = false, isNatural: Boolean = false, mainKnown: Boolean = true): Boolean =
      SquadAttack.isThirdOrFourthBase(hasTownHall, inMainMetro, isNatural, mainKnown)
    assert(third())
    assert( ! third(hasTownHall = false))
    assert( ! third(inMainMetro = true))
    assert( ! third(isNatural = true))
    assert( ! third(mainKnown = false))
  }
}
