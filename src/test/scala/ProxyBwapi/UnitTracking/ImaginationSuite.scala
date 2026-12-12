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

  test("a timeout retires only clockwork deaths, guesses stay missing") {
    // Owner order: absence is not destruction - an expired timed unit
    // or a lethally irradiated hull died by the game rules, so the
    // track retires. A warrior past its expectancy is missing, not
    // dead: the contact horizon owns the math, never the tracker.
    // Verified destroys keep their own verdict.
    assert(Imagination.timeoutOutcome(isTimedUnit = true, painfullyIrradiated = false) == Visibility.Dead)
    assert(Imagination.timeoutOutcome(isTimedUnit = false, painfullyIrradiated = true) == Visibility.Dead)
    assert(Imagination.timeoutOutcome(isTimedUnit = false, painfullyIrradiated = false) == Visibility.InvisibleMissing)
  }

  test("a long-unseen mover with no home or company stays missing") {
    // Owner order (Drag_v_LingsUpg): re-arming a track nobody has seen
    // for three minutes resurrects ghosts - the cold trail holds.
    // Buildings, burrowed hulls, home bodies and grouped units keep
    // today's recollections.
    assert(Imagination.dropsStaleTrack(isBuilding = false, likelyBurrowed = false, atHome = false, hasCompany = false, framesSinceSeen = 4320))
    assert(Imagination.dropsStaleTrack(isBuilding = false, likelyBurrowed = false, atHome = false, hasCompany = false, framesSinceSeen = 99999))
    assert( ! Imagination.dropsStaleTrack(isBuilding = false, likelyBurrowed = false, atHome = false, hasCompany = false, framesSinceSeen = 4319))
    assert( ! Imagination.dropsStaleTrack(isBuilding = true, likelyBurrowed = false, atHome = false, hasCompany = false, framesSinceSeen = 99999))
    assert( ! Imagination.dropsStaleTrack(isBuilding = false, likelyBurrowed = true, atHome = false, hasCompany = false, framesSinceSeen = 99999))
    assert( ! Imagination.dropsStaleTrack(isBuilding = false, likelyBurrowed = false, atHome = true, hasCompany = false, framesSinceSeen = 99999))
    assert( ! Imagination.dropsStaleTrack(isBuilding = false, likelyBurrowed = false, atHome = false, hasCompany = true, framesSinceSeen = 99999))
  }
}
