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

  private def searchUnclaimed(
    dressHeld: Boolean = false,
    retreatHeld: Boolean = false,
    umsMode: Boolean = true,
    isWarrior: Boolean = true,
    isReaver: Boolean = false,
    canMove: Boolean = true,
    hasVisibleEnemies: Boolean = false,
    lone: Boolean = false,
    visibleStaticCovers: Boolean = false,
    freshExists: Boolean = false,
    hasHistory: Boolean = true): Boolean =
    SearchBehavior.shouldSearchOnUnclaimed(
      dressHeld,
      retreatHeld,
      umsMode,
      isWarrior,
      isReaver,
      canMove,
      hasVisibleEnemies,
      lone,
      visibleStaticCovers,
      freshExists,
      hasHistory)

  test("a blind pack with only stale history roams on an unclaimed frame (Drag_v_LingsUpg k19/l1 timeout)") {
    // The stall: 4300 blind frames milling at the march terminus while
    // AdvanceGate flip-flopped rally/march and held hulls at the centroid
    // (HoldPosition). Hunt owns fresh trails (<=72f); past that the pack
    // must walk the last-known spots instead of standing the clock out.
    assert(searchUnclaimed())
    assert(searchUnclaimed(lone = true))
  }

  test("unclaimed-frame search keeps dress, retreat, duel and ladder hands off") {
    assert( ! searchUnclaimed(dressHeld = true))
    assert( ! searchUnclaimed(retreatHeld = true))
    assert( ! searchUnclaimed(hasVisibleEnemies = true))
    assert( ! searchUnclaimed(freshExists = true))
    assert( ! searchUnclaimed(hasHistory = false))
    assert( ! searchUnclaimed(umsMode = false))
    assert( ! searchUnclaimed(isReaver = true))
    assert( ! searchUnclaimed(canMove = false))
    assert( ! searchUnclaimed(isWarrior = false))
  }
}
