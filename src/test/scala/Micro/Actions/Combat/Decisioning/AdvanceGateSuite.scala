package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Combat.Engage.AdvanceGate
import Tactic.Squads.Decisions.MotionVerdict
import org.scalatest.funsuite.AnyFunSuite

class AdvanceGateSuite extends AnyFunSuite {

  test("an advancing posture duels unless marching home") {
    assert(AdvanceGate.decide(
      postureAdvances = Some(true), suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = false, umsDuelistAdvances = false))
    assert( ! AdvanceGate.decide(
      postureAdvances = Some(true), suicideOrYolo = false, marchHome = true,
      held = MotionVerdict.Duel, fightConsensus = true, umsDuelistAdvances = false))
  }

  test("suicide and yolo bypass a holding posture, never the march home") {
    assert(AdvanceGate.decide(
      postureAdvances = Some(false), suicideOrYolo = true, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = false, umsDuelistAdvances = false))
    assert( ! AdvanceGate.decide(
      postureAdvances = Some(false), suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = false, umsDuelistAdvances = false))
  }

  test("postureless squads ride the latched verdict through the seesaw") {
    assert(AdvanceGate.decide(
      postureAdvances = None, suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Duel, fightConsensus = false, umsDuelistAdvances = false))
    assert(AdvanceGate.decide(
      postureAdvances = None, suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = true, umsDuelistAdvances = false))
    assert( ! AdvanceGate.decide(
      postureAdvances = None, suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = false, umsDuelistAdvances = false))
    assert( ! AdvanceGate.decide(
      postureAdvances = None, suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Withdraw, fightConsensus = true, umsDuelistAdvances = false))
  }

  test("a committed UMS duelist advances on top of either vote") {
    assert(AdvanceGate.decide(
      postureAdvances = Some(false), suicideOrYolo = false, marchHome = true,
      held = MotionVerdict.Advance, fightConsensus = false, umsDuelistAdvances = true))
    assert(AdvanceGate.decide(
      postureAdvances = None, suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = false, umsDuelistAdvances = true))
  }
}
