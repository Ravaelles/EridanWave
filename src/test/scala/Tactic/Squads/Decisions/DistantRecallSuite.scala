package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class DistantRecallSuite extends AnyFunSuite {

  test("a small healthy force far from home walks home") {
    // Owner order (BetaStar drift): below fifteen warriors a hull past
    // fifty ground tiles out with more than eighty hit points is lost,
    // not posted - it marches home instead of milling far away.
    assert(DistantRecall.smallArmyUnits == 15)
    assert(DistantRecall.farHomeTiles == 50.0)
    assert(DistantRecall.healthyHp == 80)
    assert(DistantRecall.shouldRecall(combatUnits = 9, distMainTiles = 50.0, totalHp = 81))
    assert(DistantRecall.shouldRecall(combatUnits = 0, distMainTiles = 200.0, totalHp = 160))
    assert( ! DistantRecall.shouldRecall(combatUnits = 15, distMainTiles = 50.0, totalHp = 160))
    assert( ! DistantRecall.shouldRecall(combatUnits = 9, distMainTiles = 49.9, totalHp = 160))
    assert( ! DistantRecall.shouldRecall(combatUnits = 9, distMainTiles = 50.0, totalHp = 80))
    assert( ! DistantRecall.shouldRecall(combatUnits = 9, distMainTiles = 0.0, totalHp = 160))
  }
}
