package Micro.Actions.Scouting

import org.scalatest.funsuite.AnyFunSuite

class UmsSearchSuite extends AnyFunSuite {

  test("search runs only on UMS, for mobile warriors, knowing no enemy") {
    // the mop-up case: UMS map, warrior can move, contact history
    // exists, nothing known alive right now, past fifteen seconds
    assert(UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 16.0, toBoard = false))
    // ladder maps never search - the march owns blindness there
    assert( ! UmsSearch.shouldSearch(umsMode = false, isWarrior = true, isReaver = false, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 16.0, toBoard = false))
    // any known live-tracked enemy owns the frame (duel/hunt take it)
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = true, gameSeconds = 16.0, toBoard = false))
    // a blind opening with nothing ever seen never roams - the
    // march/duel owns it until first contact exists
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = true, loaded = false, hasHistory = false, anyKnownEnemy = false, gameSeconds = 16.0, toBoard = false))
    // workers, reavers, the immobile and the loaded-out never search
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = false, isReaver = false, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 16.0, toBoard = false))
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = true, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 16.0, toBoard = false))
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = false, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 16.0, toBoard = false))
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = true, loaded = true, hasHistory = true, anyKnownEnemy = false, gameSeconds = 16.0, toBoard = false))
  }

  test("search never fires inside the first fifteen game seconds") {
    assert(UmsSearch.minGameSeconds == 15.0)
    // exactly fifteen seconds is not past fifteen
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 15.0, toBoard = false))
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 0.0, toBoard = false))
    assert(UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 15.1, toBoard = false))
  }

  test("a warrior headed for its transport never searches away from boarding") {
    assert( ! UmsSearch.shouldSearch(umsMode = true, isWarrior = true, isReaver = false, canMove = true, loaded = false, hasHistory = true, anyKnownEnemy = false, gameSeconds = 60.0, toBoard = true))
  }

  test("game seconds are frames over the 24fps logic rate") {
    assert(UmsSearch.gameSecondsOf(frame = 0) == 0.0)
    assert(UmsSearch.gameSecondsOf(frame = 360) == 15.0)
    assert(UmsSearch.gameSecondsOf(frame = 361) > UmsSearch.minGameSeconds)
  }

  test("a latched spot releases on arrival, bust or hold expiry, never on flicker") {
    assert(UmsSearch.searchHoldFrames == 480)
    assert(UmsSearch.latchReleased(arrived = true, busted = false, heldFrames = 0))
    assert(UmsSearch.latchReleased(arrived = false, busted = true, heldFrames = 0))
    assert(UmsSearch.latchReleased(arrived = false, busted = false, heldFrames = 481))
    assert( ! UmsSearch.latchReleased(arrived = false, busted = false, heldFrames = 480))
    assert( ! UmsSearch.latchReleased(arrived = false, busted = false, heldFrames = 0))
  }

  test("arrival means coverage: the spot stays tabu for two hold windows") {
    assert(UmsSearch.tabuFrames == 960)
    assert(UmsSearch.tabuBlocks(expiryFrame = 1000, nowFrame = 999))
    assert( ! UmsSearch.tabuBlocks(expiryFrame = 1000, nowFrame = 1000))
    assert( ! UmsSearch.tabuBlocks(expiryFrame = 1000, nowFrame = 2000))
  }

  test("every picked spot needs a road, fliers excepted") {
    assert(UmsSearch.searchArriveTiles == 2.0)
    assert(UmsSearch.walkdownReachable(isFlying = true, reachableRegion = false))
    assert(UmsSearch.walkdownReachable(isFlying = false, reachableRegion = true))
    assert( ! UmsSearch.walkdownReachable(isFlying = false, reachableRegion = false))
  }
}
