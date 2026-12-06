package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Combat.Kernels.{TechniqueLadder, Techniques}
import org.scalatest.funsuite.AnyFunSuite

class TechniqueLadderSuite extends AnyFunSuite {

  private def base = new {
    var canMove = true
    var latchRetreat = false
    var verdictRetreat = false
    var standGroundNow = false
    var tankLeave = false
    var shouldFight = false
    var hasTarget = false
    var safePassage = false
    var targetInRange = false
    var stormHold = false
    var canFlee = true
    var retreatPermitted = false
    def decide: Techniques.Technique = TechniqueLadder.decide(
      canMove, latchRetreat, verdictRetreat, standGroundNow, tankLeave,
      shouldFight, hasTarget, safePassage, targetInRange, stormHold,
      canFlee, retreatPermitted)
  }

  test("an immobile hull fights in place") {
    val f = base; f.canMove = false
    assert(f.decide == Techniques.Fight)
  }

  test("latched and held retreats own the frame above fresh votes") {
    val latch = base; latch.latchRetreat = true
    assert(latch.decide == Techniques.Flee)
    val held = base; held.verdictRetreat = true
    assert(held.decide == Techniques.Flee)
  }

  test("a leaving tank walks out through Fallback") {
    val f = base; f.tankLeave = true
    assert(f.decide == Techniques.Fallback)
    // Standing ground pins the tank verdict: never Fallback nor Flee.
    val pinned = base; pinned.tankLeave = true; pinned.standGroundNow = true
    assert(pinned.decide == Techniques.Fight)
  }

  test("fight votes and safe passage close") {
    val vote = base; vote.shouldFight = true; vote.hasTarget = true
    assert(vote.decide == Techniques.Fight)
    val passage = base; passage.safePassage = true; passage.targetInRange = true
    assert(passage.decide == Techniques.Fight)
  }

  test("a storm stand and standing ground hold the line") {
    val storm = base; storm.stormHold = true
    assert(storm.decide == Techniques.Fight)
    val ground = base; ground.standGroundNow = true
    assert(ground.decide == Techniques.Fight)
  }

  test("hulls that may not flee walk, permitted retreats flee") {
    val walk = base; walk.canFlee = false
    assert(walk.decide == Techniques.Walk)
    val flee = base; flee.retreatPermitted = true
    assert(flee.decide == Techniques.Flee)
  }

  test("nothing claimed means walk") {
    assert(base.decide == Techniques.Walk)
  }
}
