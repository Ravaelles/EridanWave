package Macro.Actions

import org.scalatest.funsuite.AnyFunSuite

class ExpandForbiddenSuite extends AnyFunSuite {

  test("past nine minutes the base is unconditional") {
    assert( ! ExpandForbidden.check(minutes = 9.0, armyStrengthUnits = 0.0, enemyStronger = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false))
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 9.0, morphing = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false, armyStrengthUnits = 0.0))
    assert( ! ExpandForbidden.check(minutes = 12.0, armyStrengthUnits = 0.0, enemyStronger = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false))
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 12.0, morphing = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false, armyStrengthUnits = 0.0))
  }

  test("at or below 115 skim the line builds warriors, not bases") {
    // Owner order: expanding behind a handful donates the game - the
    // veto fires on the army score alone, and a morphing base gets
    // cancelled for the refund, all the way to nine minutes.
    assert(ExpandForbidden.weakArmyUnits == 115.0)
    assert(ExpandForbidden.freeMinutes == 9.0)
    assert(ExpandForbidden.check(minutes = 5.0, armyStrengthUnits = 115.0, enemyStronger = false, darkTemplarShown = false, detectionReady = true, forgeAffordable = true))
    assert(ExpandForbidden.check(minutes = 0.0, armyStrengthUnits = 0.0, enemyStronger = false, darkTemplarShown = false, detectionReady = true, forgeAffordable = true))
    assert(ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = true, darkTemplarShown = false, detectionReady = true, forgeAffordable = true, armyStrengthUnits = 115.0))
    assert( ! ExpandForbidden.check(minutes = 5.0, armyStrengthUnits = 115.1, enemyStronger = false, darkTemplarShown = false, detectionReady = true, forgeAffordable = true))
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = true, darkTemplarShown = false, detectionReady = true, forgeAffordable = true, armyStrengthUnits = 115.1))
  }

  test("ten minutes with the backbone earn the base") {
    assert( ! ExpandForbidden.check(minutes = 10.0, armyStrengthUnits = 160.0, enemyStronger = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false))
    assert(ExpandForbidden.check(minutes = 8.0, armyStrengthUnits = 159.9, enemyStronger = true, darkTemplarShown = false, detectionReady = false, forgeAffordable = false))
  }

  test("a stronger enemy forbids new bases early") {
    assert(ExpandForbidden.check(minutes = 5.0, armyStrengthUnits = 200.0, enemyStronger = true, darkTemplarShown = false, detectionReady = false, forgeAffordable = true))
    assert( ! ExpandForbidden.check(minutes = 5.0, armyStrengthUnits = 200.0, enemyStronger = false, darkTemplarShown = false, detectionReady = false, forgeAffordable = true))
  }

  test("an unanswered blade with no Forge money forbids and cancels") {
    assert(ExpandForbidden.check(minutes = 5.0, armyStrengthUnits = 200.0, enemyStronger = false, darkTemplarShown = true, detectionReady = false, forgeAffordable = false))
    assert(ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = true, darkTemplarShown = true, detectionReady = false, forgeAffordable = false, armyStrengthUnits = 200.0))
  }

  test("answered blades and affordable Forges never forbid a strong line") {
    assert( ! ExpandForbidden.check(minutes = 5.0, armyStrengthUnits = 200.0, enemyStronger = false, darkTemplarShown = true, detectionReady = true, forgeAffordable = false))
    assert( ! ExpandForbidden.check(minutes = 5.0, armyStrengthUnits = 200.0, enemyStronger = false, darkTemplarShown = true, detectionReady = false, forgeAffordable = true))
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = true, darkTemplarShown = true, detectionReady = true, forgeAffordable = false, armyStrengthUnits = 200.0))
  }

  test("nothing morphing means nothing to cancel") {
    assert( ! ExpandForbidden.shouldCancelBase(minutes = 5.0, morphing = false, darkTemplarShown = true, detectionReady = false, forgeAffordable = false, armyStrengthUnits = 0.0))
  }
}
