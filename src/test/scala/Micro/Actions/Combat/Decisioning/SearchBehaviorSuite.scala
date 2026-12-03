package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.Search.SearchBehavior

class SearchBehaviorSuite extends AnyFunSuite {

  private def search(
    umsMode: Boolean = true,
    isWarrior: Boolean = true,
    isReaver: Boolean = false,
    canMove: Boolean = true,
    hasVisibleEnemies: Boolean = false,
    loneVsVisible: Boolean = false,
    visibleStaticCovers: Boolean = false,
    freshExists: Boolean = false,
    hasHistory: Boolean = true): Boolean =
    SearchBehavior.shouldSearch(
      umsMode,
      isWarrior,
      isReaver,
      canMove,
      hasVisibleEnemies,
      loneVsVisible,
      visibleStaticCovers,
      freshExists,
      hasHistory)

  test("a blind walker with history and no fresh trail mops up") {
    assert(search())
  }

  test("macro columns never chase remembered contacts") {
    assert( ! search(umsMode = false))
    assert( ! search(umsMode = false, hasHistory = true, loneVsVisible = true))
  }

  test("reavers keep the pair doctrine, the immobile stay") {
    assert( ! search(isReaver = true))
    assert( ! search(canMove = false))
    assert( ! search(isWarrior = false))
  }

  test("fresh memories belong to the hunt - which only runs blind") {
    assert( ! search(freshExists = true))
    assert( ! search(freshExists = true, hasVisibleEnemies = false, hasHistory = true))
    // ...but the hunt stands visible frames down, so a fresh memory next
    // to a visible foe does not pin a lone hull that nobody else owns.
    assert( ! search(freshExists = true, hasVisibleEnemies = true, loneVsVisible = false))
    assert(search(freshExists = true, hasVisibleEnemies = true, loneVsVisible = true, visibleStaticCovers = false, hasHistory = true))
    assert( ! search(freshExists = true, hasVisibleEnemies = true, loneVsVisible = true, visibleStaticCovers = true, hasHistory = true))
  }

  test("a forming pack with nothing ever seen dresses out instead of roaming blind") {
    assert( ! search(hasHistory = false))
    assert( ! search(hasHistory = false, loneVsVisible = true))
    assert( ! search(hasHistory = false, hasVisibleEnemies = false, freshExists = false))
  }

  test("any visible enemy warrior owns the frame for a pack hull: no trickle out") {
    assert( ! search(hasVisibleEnemies = true))
    assert( ! search(hasVisibleEnemies = true, loneVsVisible = false))
    assert( ! search(hasVisibleEnemies = true, loneVsVisible = false, hasHistory = true))
  }

  test("a lone hull with no pack walks a visible foe down: no vanguard to protect") {
    assert(search(hasVisibleEnemies = true, loneVsVisible = true))
    assert(search(hasVisibleEnemies = true, loneVsVisible = true, hasHistory = true, freshExists = false))
  }

  test("visible statics pin even a lone hull: guns own their reach") {
    assert( ! search(hasVisibleEnemies = true, loneVsVisible = true, visibleStaticCovers = true))
    assert(search(hasVisibleEnemies = true, loneVsVisible = true, visibleStaticCovers = false))
  }

  test("a latched spot holds through flicker, then releases") {
    // Owner order (ZDLings Walk/Search flap): once the search owns a
    // frame it holds its spot - contact, arrival and the window own
    // the release, never the sight edge.
    assert(SearchBehavior.searchHoldFrames == 480)
    assert(SearchBehavior.searchArriveTiles == 2.0)
    assert(SearchBehavior.releaseSearch(hasVisibleEnemies = true, arrived = false, heldFrames = 0))
    assert(SearchBehavior.releaseSearch(hasVisibleEnemies = false, arrived = true, heldFrames = 0))
    assert(SearchBehavior.releaseSearch(hasVisibleEnemies = false, arrived = false, heldFrames = 481))
    assert( ! SearchBehavior.releaseSearch(hasVisibleEnemies = false, arrived = false, heldFrames = 480))
    assert( ! SearchBehavior.releaseSearch(hasVisibleEnemies = false, arrived = false, heldFrames = 0))
  }

  test("an invisible contact never releases the walk-down") {
    // Owner order (ZDLH closure): a sensed-but-unseen foe in range
    // releases nothing - the duel declines the invisible, so dropping
    // the latch mills the pack between the spot and the vicinity
    // instead of walking the hider down until it shows.
    assert( ! SearchBehavior.releaseSearch(hasVisibleEnemies = false, arrived = false, heldFrames = 10))
  }

  test("any live sighting beats the latched memory") {
    // Owner order (review hole): a visible warrior anywhere releases
    // the old spot even out of range - the walk-down re-picks the live
    // contact next frame instead of finishing a ghost walk while the
    // real enemy shows elsewhere. Invisible ghosts never release.
    assert(SearchBehavior.releaseSearch(hasVisibleEnemies = true, arrived = false, heldFrames = 10))
    assert( ! SearchBehavior.releaseSearch(hasVisibleEnemies = false, arrived = false, heldFrames = 10))
  }

  test("busted ghosts never draw the walk-down, live tracks do") {
    // Owner order (UMS ghost): a memory we already verified empty is
    // not a target - the walk-down chases live tracks (visible or
    // predicted-nearby) while busted ones roam through rank instead
    // of re-walking the same empty tile.
    assert(SearchBehavior.walkdownable(likelyStillThere = true))
    assert( ! SearchBehavior.walkdownable(likelyStillThere = false))
  }

  test("the walk-down needs a road, fliers excepted") {
    // Owner order (5Drag stall): a remembered foe with no land path
    // must not draw an attack-move that clamps across a wall corner
    // and hangs the order - rank and roam already check the path,
    // the walk-down takes the same gate instead of marching blind.
    assert(SearchBehavior.walkdownReachable(isFlying = true, pathExists = false))
    assert(SearchBehavior.walkdownReachable(isFlying = false, pathExists = true))
    assert( ! SearchBehavior.walkdownReachable(isFlying = false, pathExists = false))
  }

  test("a loaded gun with something hittable holds instead of walking down (1Drag_v_1Zeal)") {
    // Owner order (target flicker): the duel drops its pick for a few
    // frames while a loaded gun still bears on a hittable enemy -
    // HoldPosition auto-fires in range, attack-moving at the walk-down
    // walks past the shot. Cooling guns and empty reaches keep the
    // walk-down below.
    assert(SearchBehavior.holdsLoadedVolley(cooldownLeft = 0, hasHittableInReach = true))
    assert( ! SearchBehavior.holdsLoadedVolley(cooldownLeft = 1, hasHittableInReach = true))
    assert( ! SearchBehavior.holdsLoadedVolley(cooldownLeft = 0, hasHittableInReach = false))
  }

}
