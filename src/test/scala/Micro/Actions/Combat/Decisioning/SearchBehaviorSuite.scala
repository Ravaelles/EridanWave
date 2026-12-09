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
    freshExists: Boolean = false,
    hasHistory: Boolean = true,
    roamHeld: Boolean = false,
    stuck: Boolean = false): Boolean =
    SearchBehavior.shouldSearch(
      umsMode,
      isWarrior,
      isReaver,
      canMove,
      hasVisibleEnemies,
      freshExists,
      hasHistory,
      roamHeld,
      stuck)

  test("a blind walker with history and no fresh trail mops up") {
    assert(search())
  }

  test("macro columns never chase remembered contacts") {
    assert( ! search(umsMode = false))
    assert( ! search(umsMode = false, hasHistory = true))
  }

  test("reavers keep the pair doctrine, the immobile stay") {
    assert( ! search(isReaver = true))
    assert( ! search(canMove = false))
    assert( ! search(isWarrior = false))
  }

  test("fresh memories belong to the hunt - which only runs blind") {
    assert( ! search(freshExists = true))
    assert( ! search(freshExists = true, hasVisibleEnemies = false, hasHistory = true))
    assert( ! search(freshExists = true, hasVisibleEnemies = true))
    assert( ! search(freshExists = true, hasVisibleEnemies = true, hasHistory = true))
  }

  test("a forming pack with nothing ever seen dresses out instead of roaming blind") {
    assert( ! search(hasHistory = false))
    assert( ! search(hasHistory = false, hasVisibleEnemies = false, freshExists = false))
  }

  test("any visible enemy warrior owns the frame for a pack hull: no trickle out") {
    assert( ! search(hasVisibleEnemies = true))
    assert( ! search(hasVisibleEnemies = true, hasHistory = true))
  }

  test("a lone hull never walks a visible foe down on UMS: the duel owns live contact") {
    // Owner order: Search activates mid-fight and the walk-down trades
    // the duel's feet for a second opinion - with any visible enemy the
    // mop-up stands down, lone or not. Lone walk-downs belong to the
    // duel and the march (ChaseVisible), never to the mop-up.
    assert( ! search(hasVisibleEnemies = true))
    assert( ! search(hasVisibleEnemies = true, hasHistory = true, freshExists = false))
  }

  test("visible enemies pin every search: guns own their reach") {
    assert( ! search(hasVisibleEnemies = true))
    assert( ! search(hasVisibleEnemies = true, hasHistory = true, freshExists = false))
  }

  test("any enemy inside ten tiles pins every search, hold included (DragZeal)") {
    // Owner order (DragZeal, standing deaths under SearchHold): the
    // whole Search family - roam, walk-down, loaded hold and every
    // derivative - never runs while any alive enemy stands inside ten
    // tiles. The duel owns those frames instead of posing through
    // contact. Ten tiles, edge distance, any foe: ghosts count, because
    // a stale blip near the hull is either a live press the duel must
    // answer or nothing at all - never a search.
    assert(SearchBehavior.searchNoContactTiles == 10.0)
    assert(SearchBehavior.noEnemyNear(Seq(11.0 * 32.0, 30.0 * 32.0)))
    assert( ! SearchBehavior.noEnemyNear(Seq(11.0 * 32.0, 9.0 * 32.0)))
    assert( ! SearchBehavior.noEnemyNear(Seq(10.0 * 32.0)))
    assert(SearchBehavior.noEnemyNear(Seq.empty))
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

  test("a held roam rides out distant sighting blips, fresh trails still defer") {    // Owner order (unit-state follow-up N1, ZealDrag_v_Lings mill):
    // the same flicker that blinks the hunt blinks the search - a held
    // roam keeps walking through distant blips instead of ping-ponging
    // with the terminus walk. Fresh trails still defer to the hunt
    // itself (its own latch owns them), held roam or not.
    assert(search(hasVisibleEnemies = true, roamHeld = true))
    assert(search(hasVisibleEnemies = false, roamHeld = true))
    assert( ! search(hasVisibleEnemies = true))
    assert(search())
  }

  test("an arrived spot stays out for two hold windows, then re-arms") {
    // Owner order (5Drag stall): arrival is coverage - the re-pick
    // must not return the identical spot until the tabu lapses.
    assert(SearchBehavior.tabuFrames == 960)
    assert(SearchBehavior.tabuBlocks(expiryFrame = 2000, nowFrame = 1999))
    assert( ! SearchBehavior.tabuBlocks(expiryFrame = 2000, nowFrame = 2000))
    assert( ! SearchBehavior.tabuBlocks(expiryFrame = 2000, nowFrame = 2960))
  }

  test("a committed roam holds through distant blips, releases on empty visibility") {
    // Owner order (Drag_v_LingsUpg): re-picking on every far-off
    // blip mills the pack between destinations - only a visibly empty
    // spot, arrival, or the window releases the sweep. A visible spot
    // that still holds the enemy keeps the line walking at it instead
    // of re-picking away from a contact it just found.
    assert(SearchBehavior.releaseRoam(spotVisibleNow = true, spotHasEnemy = false, arrived = false, heldFrames = 0))
    assert(SearchBehavior.releaseRoam(spotVisibleNow = false, spotHasEnemy = false, arrived = true, heldFrames = 0))
    assert(SearchBehavior.releaseRoam(spotVisibleNow = false, spotHasEnemy = false, arrived = false, heldFrames = 481))
    assert( ! SearchBehavior.releaseRoam(spotVisibleNow = true, spotHasEnemy = true, arrived = false, heldFrames = 0))
    assert( ! SearchBehavior.releaseRoam(spotVisibleNow = false, spotHasEnemy = false, arrived = false, heldFrames = 480))
    assert( ! SearchBehavior.releaseRoam(spotVisibleNow = false, spotHasEnemy = false, arrived = false, heldFrames = 0))
  }

  test("an unmoved hull without contact, trails or a live victim sweeps") {
    // Owner order (Drag_v_LingsUpg): ten frames without a position
    // change hand the feet to the mop-up even under a held dress -
    // the march mill owns feet that go nowhere. Retreat, contact,
    // fresh trails and live targets keep theirs; busted tracks never
    // count as contact.
    assert(SearchBehavior.stuckSearchFrames == 10)
    assert(SearchBehavior.stuckRoamTiles == 30.0)
    assert(SearchBehavior.stuckToSearch(unchangedFrames = 10))
    assert(SearchBehavior.stuckToSearch(unchangedFrames = 400))
    assert( ! SearchBehavior.stuckToSearch(unchangedFrames = 9))
    assert(SearchBehavior.stuckFarEnough(distTiles = 30.0))
    assert( ! SearchBehavior.stuckFarEnough(distTiles = 29.9))
    assert(SearchBehavior.stuckMopUp(umsMode = true, unchangedFrames = 10, retreatHeld = false, nearestEnemyTiles = 10.0, freshExists = false, hasTarget = false))
    assert( ! SearchBehavior.stuckMopUp(umsMode = false, unchangedFrames = 400, retreatHeld = false, nearestEnemyTiles = 100.0, freshExists = false, hasTarget = false))
    assert( ! SearchBehavior.stuckMopUp(umsMode = true, unchangedFrames = 9, retreatHeld = false, nearestEnemyTiles = 100.0, freshExists = false, hasTarget = false))
    assert( ! SearchBehavior.stuckMopUp(umsMode = true, unchangedFrames = 400, retreatHeld = true, nearestEnemyTiles = 100.0, freshExists = false, hasTarget = false))
    assert( ! SearchBehavior.stuckMopUp(umsMode = true, unchangedFrames = 400, retreatHeld = false, nearestEnemyTiles = 9.9, freshExists = false, hasTarget = false))
    assert( ! SearchBehavior.stuckMopUp(umsMode = true, unchangedFrames = 400, retreatHeld = false, nearestEnemyTiles = 100.0, freshExists = true, hasTarget = false))
    assert( ! SearchBehavior.stuckMopUp(umsMode = true, unchangedFrames = 400, retreatHeld = false, nearestEnemyTiles = 100.0, freshExists = false, hasTarget = true))
  }

  test("a stuck hull searches through distant blips, a held hull keeps today's gate") {
    // The stuck bypass only opens the blind gate for unmoved hulls -
    // moving hulls keep the exact old verdicts.
    assert(search(hasVisibleEnemies = true, stuck = true))
    assert(search(hasVisibleEnemies = true, freshExists = true, stuck = true))
    assert( ! search(hasVisibleEnemies = true))
    assert( ! search(hasVisibleEnemies = true, freshExists = true))
    assert(search())
  }

}
