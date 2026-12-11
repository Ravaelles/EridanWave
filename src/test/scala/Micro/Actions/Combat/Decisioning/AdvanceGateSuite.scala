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

  test("one frame owns exactly one posture: retreat, fight, rally, formation") {
    // Owner order: survival first, then the duel, then the rejoin, then
    // the dress - one answer, no abstains, legs never re-derive it.
    assert(AdvanceGate.decidePosture(advance = true, straggler = true, retreatHeld = true) == AdvanceGate.Retreat)
    assert(AdvanceGate.decidePosture(advance = true, straggler = true, retreatHeld = false) == AdvanceGate.Fight)
    assert(AdvanceGate.decidePosture(advance = true, straggler = false, retreatHeld = false) == AdvanceGate.Fight)
    assert(AdvanceGate.decidePosture(advance = false, straggler = true, retreatHeld = false) == AdvanceGate.Rally)
    assert(AdvanceGate.decidePosture(advance = false, straggler = false, retreatHeld = false) == AdvanceGate.Formation)
    assert(AdvanceGate.decidePosture(advance = false, straggler = false, retreatHeld = true) == AdvanceGate.Retreat)
  }

  test("the gate needs eyes inside fifteen tiles, nothing farther") {
    // Owner order (Drag_v_LingsUpg endgame): with no visible enemy
    // inside fifteen the duel owns nothing - the march mill at the goal
    // only trades the sweep for posing. Anything farther belongs to
    // the sweep, never to the gate.
    // inside fifteen the duel owns nothing - the march mill at the goal
    // only trades the sweep for posing. Anything farther belongs to
    // the sweep, never to the gate.
    assert(AdvanceGate.advanceEnemyTiles == 15.0)
    assert(AdvanceGate.enemyInAdvanceRange(distTiles = 0.0))
    assert(AdvanceGate.enemyInAdvanceRange(distTiles = 15.0))
    assert( ! AdvanceGate.enemyInAdvanceRange(distTiles = 15.1))
    assert( ! AdvanceGate.enemyInAdvanceRange(distTiles = 100.0))
  }

  test("the gate needs guns, not eyes: unarmed scouts never justify the advance") {
    // Owner order (Steamhammer zealot flap): with no live visible enemy
    // able to hit us inside fifteen tiles the duel attack owns every
    // frame - no slot dance, no formation, only engage.
    assert(AdvanceGate.enemyArmedNear(distTiles = 0.0))
    assert(AdvanceGate.enemyArmedNear(distTiles = 15.0))
    assert( ! AdvanceGate.enemyArmedNear(distTiles = 15.1))
    assert( ! AdvanceGate.enemyArmedNear(distTiles = 100.0))
  }

  test("a quiet drill stands the duel down, fighting drill keeps its vote") {
    // Owner order: while the pack forms with no contact the line
    // dresses instead of dueling - AdvanceGate never fights Formation
    // over the opening. Contact, retreats and duels keep their frames.
    assert( ! AdvanceGate.decide(
      postureAdvances = Some(true), suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = true, umsDuelistAdvances = true,
      drillQuiet = true))
    assert(AdvanceGate.decide(
      postureAdvances = Some(true), suicideOrYolo = false, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = true, umsDuelistAdvances = true,
      drillQuiet = false))
    assert(AdvanceGate.decide(
      postureAdvances = Some(false), suicideOrYolo = true, marchHome = false,
      held = MotionVerdict.Advance, fightConsensus = false, umsDuelistAdvances = false,
      drillQuiet = false))
  }
}
