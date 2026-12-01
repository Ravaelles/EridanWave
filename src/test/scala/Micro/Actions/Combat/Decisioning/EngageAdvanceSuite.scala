package Micro.Actions.Combat.Decisioning

import Tactic.Squads.Decisions.MotionVerdict
import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.EngageAdvance

class EngageAdvanceSuite extends AnyFunSuite {

  test("a held duel advances through a dead consensus, never marching home") {
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = false, marchHome = false))
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = true, marchHome = true))
  }

  test("a held retreat never duels on the way out") {
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Withdraw, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Withdraw, fightConsensus = false, marchHome = false))
  }

  test("dress and the open march keep the old consensus gate") {
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Dress, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Dress, fightConsensus = false, marchHome = false))
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = false, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = true, marchHome = true))
  }

  test("the outlier rally stands down on a held withdraw, never on drill or duel holds") {
    assert(EngageAdvance.outlierRallyStandsDown(MotionVerdict.Withdraw))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Duel))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Dress))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Advance))
  }

  test("arrived holds break on live contact (Drag_v_LingsUpg f12/f29 HoldPosition with AttackUnit f15+)") {
    // A hull that reached its drill terminus or its rally home holds
    // only pre-contact - standing on HoldPosition while lings chew it
    // donates the hull. Under live fire the feet keep moving instead.
    assert(EngageAdvance.shouldHoldOnArrival(hasLiveContact = false))
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = true))
  }
}
