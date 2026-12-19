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
    var visibleContact = true
    var atRetreatGoal = false
    var regroupToMedoid = false
    def decide: Techniques.Technique = TechniqueLadder.decide(
      canMove, latchRetreat, verdictRetreat, standGroundNow, tankLeave,
      shouldFight, hasTarget, safePassage, targetInRange, stormHold,
      canFlee, retreatPermitted, visibleContact, atRetreatGoal, regroupToMedoid)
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

  test("no visible enemy near means no flee, whatever the latch remembers") {
    // Owner order (BetaStar f7825 flap): with no VISIBLE enemy inside
    // twenty tiles the hull does not flee - a latched, held or merely
    // permitted retreat all stand down and the march owns the frame.
    val latched = base; latched.latchRetreat = true; latched.visibleContact = false
    assert(latched.decide == Techniques.Walk)
    val held = base; held.verdictRetreat = true; held.visibleContact = false
    assert(held.decide == Techniques.Walk)
    val permitted = base; permitted.retreatPermitted = true; permitted.visibleContact = false
    assert(permitted.decide == Techniques.Walk)
    val seen = base; seen.latchRetreat = true; seen.visibleContact = true
    assert(seen.decide == Techniques.Flee)
  }

  test("already at the retreat goal: no flee executes") {
    // Owner order (BetaStar f8722): when the distance to the
    // retreat destination is inside the arrival band, the flee
    // legs execute NOTHING - latched, held-verdict and permitted
    // retreats all stand down and the march owns the frame.
    val latched = base; latched.latchRetreat = true; latched.atRetreatGoal = true
    assert(latched.decide == Techniques.Walk)
    val held = base; held.verdictRetreat = true; held.atRetreatGoal = true
    assert(held.decide == Techniques.Walk)
    val permitted = base; permitted.retreatPermitted = true; permitted.atRetreatGoal = true
    assert(permitted.decide == Techniques.Walk)
    val fleeing = base; fleeing.latchRetreat = true; fleeing.atRetreatGoal = false
    assert(fleeing.decide == Techniques.Flee)
  }

  test("regrouping to the medoid stands every flee down") {
    // Owner order (BetaStar f16561): while retreating far from
    // the squad center, the hull walks the medoid (rear hulls
    // forward, front hulls in) - the technique walks, never flees
    // backward past its own pack. Inside eight tiles the flee
    // legs resume toward the base.
    val latched = base; latched.latchRetreat = true; latched.regroupToMedoid = true
    assert(latched.decide == Techniques.Walk)
    val held = base; held.verdictRetreat = true; held.regroupToMedoid = true
    assert(held.decide == Techniques.Walk)
    val permitted = base; permitted.retreatPermitted = true; permitted.regroupToMedoid = true
    assert(permitted.decide == Techniques.Walk)
    val fleeing = base; fleeing.verdictRetreat = true; fleeing.regroupToMedoid = false
    assert(fleeing.decide == Techniques.Flee)
  }

  test("nothing claimed means walk") {
    assert(base.decide == Techniques.Walk)
  }
}
