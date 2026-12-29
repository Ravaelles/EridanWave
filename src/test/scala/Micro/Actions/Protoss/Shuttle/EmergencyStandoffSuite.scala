package Micro.Actions.Protoss.Shuttle

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class EmergencyStandoffSuite extends AnyFunSuite {

  test("wound bonus: healthy pair boards at the base berth, dying pair five tiles further (owner order 2026-12-29)") {
    assert(EmergencyStandoff.maxBonusTiles == 5.0)
    assert(EmergencyStandoff.bonusTiles(0.0) == 0.0)
    assert(EmergencyStandoff.bonusTiles(0.5) == 2.5)
    assert(EmergencyStandoff.bonusTiles(1.0) == 5.0)
    assert(EmergencyStandoff.stagingBaseTiles == 2.0)
  }

  test("staging and dropoff shift away from the nearest enemy by base plus bonus") {
    val passenger = Pixel(1000, 1000)
    val enemy = Pixel(2000, 1000)
    // healthy: base berth only (2 tiles west of the passenger)
    assert(EmergencyStandoff.stagingPixel(passenger, enemy, bonusTiles = 0.0) == Pixel(936, 1000))
    // death's door: base + 5 tiles west
    assert(EmergencyStandoff.stagingPixel(passenger, enemy, bonusTiles = 5.0) == Pixel(776, 1000))
    // dropoff goal shifts by the bonus alone
    assert(EmergencyStandoff.shiftedGoal(passenger, enemy, bonusTiles = 5.0) == Pixel(840, 1000))
    assert(EmergencyStandoff.shiftedGoal(passenger, enemy, bonusTiles = 0.0) == passenger)
  }
}
