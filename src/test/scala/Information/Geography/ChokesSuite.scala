package Information.Geography

import org.scalatest.funsuite.AnyFunSuite

class ChokesSuite extends AnyFunSuite {

  test("only narrow lanes stage: pockets wider than ten tiles are out") {
    // Owner order: the staging choke must be a lane a line can hold -
    // a wide-open passage is open ground, not a choke.
    assert(Chokes.maxMiddleDiameterTiles == 10.0)
    assert(Chokes.narrowEnough(diameterPixels = 9.9 * 32.0))
    assert( ! Chokes.narrowEnough(diameterPixels = 10.0 * 32.0))
    assert( ! Chokes.narrowEnough(diameterPixels = 40.0 * 32.0))
  }

  test("the staging lane lies past our natural, never inside it") {
    // Owner order: the middle choke is the nearest lane further out
    // than our own exit - the pack stages on its own side, never
    // inside its own walls.
    assert(Chokes.beyondNatural(ourDistTiles = 20.0, naturalDistTiles = 10.0))
    assert( ! Chokes.beyondNatural(ourDistTiles = 10.0, naturalDistTiles = 10.0))
    assert( ! Chokes.beyondNatural(ourDistTiles = 5.0, naturalDistTiles = 10.0))
  }
}
