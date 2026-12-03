package Micro.Actions.Protoss.Detector

import Mathematics.Points.Tile
import org.scalatest.funsuite.AnyFunSuite

class ObserverOvermindSuite extends AnyFunSuite {

  test("the overmind flies on UMS with no known enemies") {
    // Owner order: endgame eyes stop babysitting and go looking -
    // nobody visible and no live tracks means nobody to follow, even
    // if ghosts are still remembered somewhere.
    assert(ObserverOvermind.oversees(umsMode = true, isObserver = true, hasKnownEnemies = false, supplyUsed = 20, hasBuildingPosition = false))
    assert( ! ObserverOvermind.oversees(umsMode = true, isObserver = true, hasKnownEnemies = true, supplyUsed = 20, hasBuildingPosition = false))
  }

  test("a maxed army with no building position sends the eye anyway") {
    // Owner order: past 150 supply with no known enemy building the
    // eye goes looking even while bodies are still tracked - the
    // base is what wins the game, not the stragglers.
    assert(ObserverOvermind.oversees(umsMode = true, isObserver = true, hasKnownEnemies = true, supplyUsed = 151, hasBuildingPosition = false))
    assert( ! ObserverOvermind.oversees(umsMode = true, isObserver = true, hasKnownEnemies = true, supplyUsed = 150, hasBuildingPosition = false))
    assert( ! ObserverOvermind.oversees(umsMode = true, isObserver = true, hasKnownEnemies = true, supplyUsed = 151, hasBuildingPosition = true))
  }

  test("the overmind never flies off UMS or on non-eyes") {
    assert( ! ObserverOvermind.oversees(umsMode = false, isObserver = true, hasKnownEnemies = false, supplyUsed = 20, hasBuildingPosition = false))
    assert( ! ObserverOvermind.oversees(umsMode = true, isObserver = false, hasKnownEnemies = false, supplyUsed = 20, hasBuildingPosition = false))
  }

  test("the freshest trail leads, arrival releases the spot") {
    assert(ObserverOvermind.lastSeen(Seq((1, 1, 100), (2, 2, 300), (3, 3, 200))).contains((2, 2)))
    assert(ObserverOvermind.lastSeen(Seq.empty).isEmpty)
    assert(ObserverOvermind.arrived(distTiles = 3.0))
    assert( ! ObserverOvermind.arrived(distTiles = 3.1))
    assert(ObserverOvermind.roamTile(0.5, 0.25, 128, 64) == Tile(64, 16))
    assert(ObserverOvermind.roamTile(2.0, -1.0, 128, 64) == Tile(127, 0))
  }
}
