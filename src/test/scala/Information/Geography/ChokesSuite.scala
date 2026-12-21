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
    assert(Chokes.beyondNatural(ourDistPixels = 20.0, naturalDistPixels = 10.0))
    assert( ! Chokes.beyondNatural(ourDistPixels = 10.0, naturalDistPixels = 10.0))
    assert( ! Chokes.beyondNatural(ourDistPixels = 5.0, naturalDistPixels = 10.0))
  }

  test("the staging lane sits on the way to the enemy, not the nearest pocket") {
    // Owner order: nearest-to-home past the natural stages the wrong
    // pocket whenever the enemy holds the far side (TauCross) - the lane
    // minimizing natural-exit -> lane -> enemy-main is the marched-through
    // lane, so the sum of the legs owns the pick, never home distance.
    assert(Chokes.towardEnemy(naturalToLanePixels = 10.0, laneToFoePixels = 10.0) == 20.0)
    assert(Chokes.towardEnemy(naturalToLanePixels = 5.0, laneToFoePixels = 60.0) >
      Chokes.towardEnemy(naturalToLanePixels = 30.0, laneToFoePixels = 30.0))
  }
}
