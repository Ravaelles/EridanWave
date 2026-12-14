package Macro.Actions

import org.scalatest.funsuite.AnyFunSuite

class ExpandForbiddenSuite extends AnyFunSuite {

  test("past nine minutes the base is unconditional") {
    assert( ! ExpandForbidden.check(minutes = 9.0, advantageScore = 0.0, enemyStronger = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false))
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 9.0, morphing = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false, advantageScore = 0.0))
    assert( ! ExpandForbidden.check(minutes = 12.0, advantageScore = 0.0, enemyStronger = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false))
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 12.0, morphing = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false, advantageScore = 0.0))
  }

  test("at or below +15% the line builds warriors, not bases") {
    // Owner order: expanding without a commanding advantage donates
    // the game - the veto fires on the global score alone, and a
    // morphing base gets cancelled for the refund, all the way to
    // nine minutes.
    assert(ExpandForbidden.advantageBar == 115.0)
    assert(ExpandForbidden.freeMinutes == 9.0)
    assert(ExpandForbidden.check(minutes = 5.0, advantageScore = 115.0, enemyStronger = false, darkTemplarShown = false, detectionReady = true, forgeAffordable = true))
    assert(ExpandForbidden.check(minutes = 0.0, advantageScore = 0.0, enemyStronger = false, darkTemplarShown = false, detectionReady = true, forgeAffordable = true))
    assert(ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = true, darkTemplarShown = false, detectionReady = true, forgeAffordable = true, advantageScore = 115.0))
    assert( ! ExpandForbidden.check(minutes = 5.0, advantageScore = 115.1, enemyStronger = false, darkTemplarShown = false, detectionReady = true, forgeAffordable = true))
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = true, darkTemplarShown = false, detectionReady = true, forgeAffordable = true, advantageScore = 115.1))
  }

  test("a stronger enemy forbids new bases early") {
    assert(ExpandForbidden.check(minutes = 5.0, advantageScore = 200.0, enemyStronger = true, darkTemplarShown = false, detectionReady = false, forgeAffordable = true))
    assert( ! ExpandForbidden.check(minutes = 5.0, advantageScore = 200.0, enemyStronger = false, darkTemplarShown = false, detectionReady = false, forgeAffordable = true))
  }

  test("an unanswered blade with no Forge money forbids and cancels") {
    assert(ExpandForbidden.check(minutes = 5.0, advantageScore = 200.0, enemyStronger = false, darkTemplarShown = true, detectionReady = false, forgeAffordable = false))
    assert(ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false, advantageScore = 200.0))
  }

  test("answered blades and affordable Forges never forbid a commanding line") {
    assert( ! ExpandForbidden.check(minutes = 5.0, advantageScore = 200.0, enemyStronger = false, darkTemplarShown = true, detectionReady = true, forgeAffordable = false))
    assert( ! ExpandForbidden.check(minutes = 5.0, advantageScore = 200.0, enemyStronger = false, darkTemplarShown = true, detectionReady = false, forgeAffordable = true))
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = true, darkTemplarShown = true, detectionReady = true, forgeAffordable = false, advantageScore = 200.0))
  }

  test("nothing morphing means nothing to cancel") {
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = false, darkTemplarShown = true, detectionReady = false, forgeAffordable = false, advantageScore = 0.0))
  }

  test("at or above this global score the line may expand") {
    assert(ExpandForbidden.advantageBar == 115.0)
    assert(ExpandForbidden.freeMinutes == 9.0)
  }

  test("reactive expands wait for a commanding +15% before nine minutes") {
    // Owner order: planned openers never read this gate, so only
    // mid-game greed gets held to the army it can defend.
    assert(ExpandForbidden.forbidWeakReactive(minutes = 5.0, advantageScore = 115.0))
    assert(ExpandForbidden.forbidWeakReactive(minutes = 0.0, advantageScore = 0.0))
    assert( ! ExpandForbidden.forbidWeakReactive(minutes = 5.0, advantageScore = 115.1))
    assert( ! ExpandForbidden.forbidWeakReactive(minutes = 9.0, advantageScore = 0.0))
  }
}
