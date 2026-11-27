package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class TradeSenseSuite extends AnyFunSuite {

  test("even duel needs more hull than bill") {
    // 100 hp each, 1 dps each: the bill equals my hull, so I hold.
    assert( ! TradeSense.worthDuel(myHp = 100, targetHp = 100, myDps = 1.0, enemyDpsOnMe = 1.0, ourEngaged = 1))
    assert(TradeSense.worthDuel(myHp = 101, targetHp = 100, myDps = 1.0, enemyDpsOnMe = 1.0, ourEngaged = 1))
  }

  test("three guns on me alone is a donation") {
    assert( ! TradeSense.worthDuel(myHp = 180, targetHp = 90, myDps = 1.0, enemyDpsOnMe = 3.0, ourEngaged = 1))
  }

  test("three guns split over three of ours is a fight") {
    assert(TradeSense.worthDuel(myHp = 180, targetHp = 90, myDps = 1.0, enemyDpsOnMe = 3.0, ourEngaged = 3))
  }

  test("eight guns on me alone is suicide, eight on eight is a brawl") {
    assert( ! TradeSense.worthDuel(myHp = 100, targetHp = 90, myDps = 1.0, enemyDpsOnMe = 8.0, ourEngaged = 1))
    assert(TradeSense.worthDuel(myHp = 100, targetHp = 90, myDps = 1.0, enemyDpsOnMe = 8.0, ourEngaged = 8))
  }

  test("no damage on the victim never trades") {
    assert( ! TradeSense.worthDuel(myHp = 100, targetHp = 100, myDps = 0.0, enemyDpsOnMe = 0.0, ourEngaged = 1))
  }

  test("margin prices caution") {
    assert(TradeSense.worthDuel(myHp = 100, targetHp = 60, myDps = 1.0, enemyDpsOnMe = 1.0, ourEngaged = 1, margin = 1.0))
    assert( ! TradeSense.worthDuel(myHp = 100, targetHp = 60, myDps = 1.0, enemyDpsOnMe = 1.0, ourEngaged = 1, margin = 2.0))
  }

  test("kill frames divide health by rate, never by nothing") {
    assert(TradeSense.killFrames(180.0, 0.5) == 360.0)
    assert(TradeSense.killFrames(180.0, 0.0) == Double.PositiveInfinity)
  }

  test("expected dps splits evenly, never by nobody") {
    assert(TradeSense.expectedDps(3.0, 1) == 3.0)
    assert(TradeSense.expectedDps(3.0, 3) == 1.0)
    assert(TradeSense.expectedDps(0.0, 0) == 0.0)
  }
}
