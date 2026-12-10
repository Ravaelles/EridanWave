package Micro.Actions.Protoss.ReaverShuttle

import org.scalatest.funsuite.AnyFunSuite

class ReaverAnchorSuite extends AnyFunSuite {

  test("a fresh hull holds the pack line") {
    assert( ! ReaverAnchor.shouldBackToPack(reaverMainTiles = 100.0, armyMainTiles = 100.0, wound01 = 0.0))
    assert(ReaverAnchor.shouldBackToPack(reaverMainTiles = 100.1, armyMainTiles = 100.0, wound01 = 0.0))
  }

  test("a wounded hull keeps extra distance home") {
    assert( ! ReaverAnchor.shouldBackToPack(reaverMainTiles = 96.0, armyMainTiles = 100.0, wound01 = 1.0))
    assert(ReaverAnchor.shouldBackToPack(reaverMainTiles = 96.1, armyMainTiles = 100.0, wound01 = 1.0))
    assert( ! ReaverAnchor.shouldBackToPack(reaverMainTiles = 98.0, armyMainTiles = 100.0, wound01 = 0.5))
    assert(ReaverAnchor.shouldBackToPack(reaverMainTiles = 98.1, armyMainTiles = 100.0, wound01 = 0.5))
  }

  test("a hull behind the pack fights on") {
    assert( ! ReaverAnchor.shouldBackToPack(reaverMainTiles = 90.0, armyMainTiles = 100.0, wound01 = 1.0))
  }

  test("no enemy ground weapon inside eleven tiles means no withdrawal in PvP and PvZ") {
    // Owner order: Potshot/PairWalkArmy/BackToPack never withdraw while
    // no enemy ground weapon stands inside eleven tiles - there is
    // nothing to retreat from, so the hull holds and shoots.
    assert(ReaverAnchor.harmlessTiles == 11.0)
    assert(ReaverAnchor.harmlessNeighborhood(enemyIsProtoss = true, enemyIsZerg = false, nearestGroundThreatTiles = 11.01))
    assert(ReaverAnchor.harmlessNeighborhood(enemyIsProtoss = false, enemyIsZerg = true, nearestGroundThreatTiles = 50.0))
    assert(ReaverAnchor.harmlessNeighborhood(enemyIsProtoss = true, enemyIsZerg = false, nearestGroundThreatTiles = Double.PositiveInfinity))
    assert( ! ReaverAnchor.harmlessNeighborhood(enemyIsProtoss = true, enemyIsZerg = false, nearestGroundThreatTiles = 11.0))
    assert( ! ReaverAnchor.harmlessNeighborhood(enemyIsProtoss = true, enemyIsZerg = false, nearestGroundThreatTiles = 3.0))
    assert( ! ReaverAnchor.harmlessNeighborhood(enemyIsProtoss = false, enemyIsZerg = true, nearestGroundThreatTiles = 10.99))
  }

  test("Terran siege keeps its own game, the eleven-tile rule stays PvP and PvZ") {
    // Sieged tanks outrange the radius, so holding blind would donate
    // the hull - the tank legs keep their withdrawals.
    assert( ! ReaverAnchor.harmlessNeighborhood(enemyIsProtoss = false, enemyIsZerg = false, nearestGroundThreatTiles = 50.0))
    assert( ! ReaverAnchor.harmlessNeighborhood(enemyIsProtoss = false, enemyIsZerg = false, nearestGroundThreatTiles = Double.PositiveInfinity))
  }

  test("a fresh hull never withdraws, only a holed one walks") {
    // Owner order: missing 38 shields or fewer the Reaver holds and
    // shoots - no pack anchor, no army rejoin, no static back-off.
    assert(ReaverAnchor.freshShieldWound == 38)
    assert(ReaverAnchor.freshHullHolds(0))
    assert(ReaverAnchor.freshHullHolds(38))
    assert( ! ReaverAnchor.freshHullHolds(39))
    assert( ! ReaverAnchor.freshHullHolds(100))
  }
}
