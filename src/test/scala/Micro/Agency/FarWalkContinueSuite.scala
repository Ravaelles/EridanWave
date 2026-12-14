package Micro.Agency

import org.scalatest.funsuite.AnyFunSuite

class FarWalkContinueSuite extends AnyFunSuite {

  test("far goals and near foes read off the owner's bars") {
    assert(FarWalkContinue.foeHorizonTiles == 15.0)
    assert(FarWalkContinue.farGoalTiles == 2.0)
    assert(FarWalkContinue.goalIsFar(2.1))
    assert( ! FarWalkContinue.goalIsFar(2.0))
    assert(FarWalkContinue.foeNear(15.0))
    assert( ! FarWalkContinue.foeNear(15.1))
  }

  test("a moving far Move with no foe near keeps cruising") {
    // Owner order, Crona flap: no land warrior in fifteen, walking,
    // standing Move at a far goal - the order rides, nobody re-decides.
    assert(FarWalkContinue.continues(moving = true, orderIsMove = true, orderGoalFar = true, noLandFoeNear = true, stuck = false, retreating = false))
  }

  test("stands, other orders, arrivals, foes, stuck hulls and retreats hand the frame back") {
    // Sharp both ways, no band: any failed input drops the cruise the
    // frame it fails, so contact and recovery always preempt the walk -
    // a stuck hull never coasts through its recovery window.
    assert( ! FarWalkContinue.continues(moving = false, orderIsMove = true, orderGoalFar = true, noLandFoeNear = true, stuck = false, retreating = false))
    assert( ! FarWalkContinue.continues(moving = true, orderIsMove = false, orderGoalFar = true, noLandFoeNear = true, stuck = false, retreating = false))
    assert( ! FarWalkContinue.continues(moving = true, orderIsMove = true, orderGoalFar = false, noLandFoeNear = true, stuck = false, retreating = false))
    assert( ! FarWalkContinue.continues(moving = true, orderIsMove = true, orderGoalFar = true, noLandFoeNear = false, stuck = false, retreating = false))
    assert( ! FarWalkContinue.continues(moving = true, orderIsMove = true, orderGoalFar = true, noLandFoeNear = true, stuck = true, retreating = false))
    assert( ! FarWalkContinue.continues(moving = true, orderIsMove = true, orderGoalFar = true, noLandFoeNear = true, stuck = false, retreating = true))
  }
}
