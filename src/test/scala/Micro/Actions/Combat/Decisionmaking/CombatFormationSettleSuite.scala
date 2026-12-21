package Micro.Actions.Combat.Decisionmaking

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class CombatFormationSettleSuite extends AnyFunSuite {

  test("a held dress slot creeps one tile toward the enemy per hold cycle") {
    assert(Combat.dressCreepHoldFrames == 48)
    assert(Combat.dressCreepStepPx == 32.0)
    assert(Combat.creepSlotToward(Pixel(0, 0), Pixel(320, 0), stepPx = 32.0) == Pixel(32, 0))
    // capped at the anchor: a step past it lands on it, never beyond
    assert(Combat.creepSlotToward(Pixel(300, 0), Pixel(320, 0), stepPx = 32.0) == Pixel(320, 0))
    assert(Combat.creepSlotToward(Pixel(320, 0), Pixel(320, 0), stepPx = 32.0) == Pixel(320, 0))
    val diagonal = Combat.creepSlotToward(Pixel(0, 0), Pixel(300, 400), stepPx = 50.0)
    assert(math.abs(diagonal.pixelDistance(Pixel(0, 0)) - 50.0) < 3.0)
  }

  test("the walk settle gate is the 12/15-tile formation range") {
    assert(Combat.dressTravelMaxFrames == 240)
    assert(Combat.enemyWithinFormationRange(nearestFoeEdgePx = 12.0 * 32, terranSieged = false))
    assert( ! Combat.enemyWithinFormationRange(nearestFoeEdgePx = 12.0 * 32 + 1, terranSieged = false))
    assert(Combat.enemyWithinFormationRange(nearestFoeEdgePx = 15.0 * 32, terranSieged = true))
    assert( ! Combat.enemyWithinFormationRange(nearestFoeEdgePx = Double.PositiveInfinity, terranSieged = false))
  }

  test("a shields-spent dragoon kites only when enabled and unable to fire yet") {
    assert(Combat.woundedKiteMaxShields == 5)
    assert(Combat.woundedKiteMinCooldown == 7)
    assert(Combat.woundedDragoonKites(shields = 5, cooldownLeft = 7, enabled = true))
    assert(Combat.woundedDragoonKites(shields = 0, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 6, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 80, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 5, cooldownLeft = 6, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 0, cooldownLeft = 0, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 0, cooldownLeft = 40, enabled = false))
  }

}
