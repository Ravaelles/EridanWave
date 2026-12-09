package ProxyBwapi.UnitTracking

import org.scalatest.funsuite.AnyFunSuite

class ImaginationSuite extends AnyFunSuite {

  test("a track on a tile we see empty right now is busted") {
    // Owner order (UMS ghost): the brown rectangle is a memory, not a
    // unit - staring at its tile with live vision and finding nothing
    // invalidates the track this frame, not in 480. Buildings and
    // burrowed hulls own their branches above.
    assert(Imagination.ghostBusted(tileVisibleNow = true, isBuilding = false, likelyBurrowed = false))
    assert( ! Imagination.ghostBusted(tileVisibleNow = false, isBuilding = false, likelyBurrowed = false))
    assert( ! Imagination.ghostBusted(tileVisibleNow = true, isBuilding = true, likelyBurrowed = false))
    assert( ! Imagination.ghostBusted(tileVisibleNow = true, isBuilding = false, likelyBurrowed = true))
  }

  test("a bust newer than the sighting stays missing, a re-sighting resumes") {
    // Owner order 2026-12-10 (Upg ghost loop): newer negative
    // information beats the older track - no resurrection through
    // prediction until something is actually seen again.
    assert(Imagination.bustSuppressesPrediction(frameBusted = 1000, lastSeen = 500))
    assert( ! Imagination.bustSuppressesPrediction(frameBusted = 500, lastSeen = 1000))
    assert( ! Imagination.bustSuppressesPrediction(frameBusted = 500, lastSeen = 500))
  }
}
