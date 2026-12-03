package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.Combat.Decisioning.Combat.Kernels.AbuseSpacing
import org.scalatest.funsuite.AnyFunSuite

class AbuseSpacingSuite extends AnyFunSuite {

  test("warriors widen the space, targeted and faster ones more") {
    assert(AbuseSpacing.basePixels == 16.0)
    assert(AbuseSpacing.widenForWarrior(isWarriorThreat = false, targetedByThreat = false, foeFasterThanUs = false, current = 16.0) == 16.0)
    assert(AbuseSpacing.widenForWarrior(isWarriorThreat = true, targetedByThreat = false, foeFasterThanUs = false, current = 16.0) == 48.0)
    assert(AbuseSpacing.widenForWarrior(isWarriorThreat = true, targetedByThreat = true, foeFasterThanUs = false, current = 16.0) == 80.0)
    assert(AbuseSpacing.widenForWarrior(isWarriorThreat = true, targetedByThreat = true, foeFasterThanUs = true, current = 16.0) == 112.0)
    assert(AbuseSpacing.widenForWarrior(isWarriorThreat = false, targetedByThreat = true, foeFasterThanUs = true, current = 16.0) == 16.0)
  }

  test("a range edge we own clamps the space, never widens it") {
    assert(AbuseSpacing.clampForRange(canAttackThreat = true, rangeDifferential = 64.0, current = 112.0) == 32.0)
    assert(AbuseSpacing.clampForRange(canAttackThreat = true, rangeDifferential = 0.0, current = 112.0) == 112.0)
    assert(AbuseSpacing.clampForRange(canAttackThreat = true, rangeDifferential = -10.0, current = 112.0) == 112.0)
    assert(AbuseSpacing.clampForRange(canAttackThreat = false, rangeDifferential = 64.0, current = 112.0) == 112.0)
  }

  test("a ready gun caps the space inside its own reach") {
    assert(AbuseSpacing.capForTarget(targetReady = true, rangeOrMaxPx = 128.0, current = 200.0) == 104.0)
    assert(AbuseSpacing.capForTarget(targetReady = false, rangeOrMaxPx = 128.0, current = 200.0) == 200.0)
    assert(AbuseSpacing.capForTarget(targetReady = true, rangeOrMaxPx = 128.0, current = 50.0) == 50.0)
  }
}
