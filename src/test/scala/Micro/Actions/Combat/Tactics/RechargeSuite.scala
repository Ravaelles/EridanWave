package Micro.Actions.Combat.Tactics

import org.scalatest.funsuite.AnyFunSuite

class RechargeSuite extends AnyFunSuite {

  test("recharge only for real shield damage and a battery worth the walk") {
    assert(Recharge.minShieldWound == 15)
    assert(Recharge.maxBatteryTiles == 15.0)
    // scratch damage never sends a hull battery-ward
    assert( ! Recharge.worthRecharging(shieldWound = 15, nearestBatteryTiles = 0.0))
    assert( ! Recharge.worthRecharging(shieldWound = 0, nearestBatteryTiles = 3.0))
    // real damage with a near battery: recharge
    assert(Recharge.worthRecharging(shieldWound = 16, nearestBatteryTiles = 15.0))
    assert(Recharge.worthRecharging(shieldWound = 80, nearestBatteryTiles = 0.0))
    // real damage, battery too far to be worth the trip
    assert( ! Recharge.worthRecharging(shieldWound = 80, nearestBatteryTiles = 15.01))
  }
}
