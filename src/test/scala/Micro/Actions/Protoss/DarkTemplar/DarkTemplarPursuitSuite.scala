package Micro.Actions.Protoss.DarkTemplar

import org.scalatest.funsuite.AnyFunSuite

class DarkTemplarPursuitSuite extends AnyFunSuite {

  test("an arrived-but-unseen ghost is dropped, nothing else is") {
    assert(DarkTemplarPursuit.shouldDropGhost(distTilesToGhost = 0.0, ghostVisible = false))
    assert(DarkTemplarPursuit.shouldDropGhost(distTilesToGhost = 4.0, ghostVisible = false))
    assert( ! DarkTemplarPursuit.shouldDropGhost(distTilesToGhost = 4.01, ghostVisible = false))
    assert( ! DarkTemplarPursuit.shouldDropGhost(distTilesToGhost = 40.0, ghostVisible = false))
    assert( ! DarkTemplarPursuit.shouldDropGhost(distTilesToGhost = 0.0, ghostVisible = true))
  }

  test("a moving hull inside three tiles of an unengageable memory re-picks, nothing else does") {
    // Owner order: walking at a ghost that cannot be hit donates the
    // walk - the hunt drops it for this frame and keeps going instead
    // of standing the arrival out. A victim in range never yields (the
    // volley is the point), visible victims never yield (closing the
    // last tile is the kill), standing hulls keep today's hold, and
    // far fixes keep walking.
    assert(DarkTemplarPursuit.walkStopTiles == 3.0)
    assert(DarkTemplarPursuit.shouldYieldStale(distTilesToGhost = 3.0, ghostVisible = false, moving = true, inRange = false))
    assert(DarkTemplarPursuit.shouldYieldStale(distTilesToGhost = 0.0, ghostVisible = false, moving = true, inRange = false))
    assert( ! DarkTemplarPursuit.shouldYieldStale(distTilesToGhost = 3.01, ghostVisible = false, moving = true, inRange = false))
    assert( ! DarkTemplarPursuit.shouldYieldStale(distTilesToGhost = 3.0, ghostVisible = true, moving = true, inRange = false))
    assert( ! DarkTemplarPursuit.shouldYieldStale(distTilesToGhost = 3.0, ghostVisible = false, moving = false, inRange = false))
    assert( ! DarkTemplarPursuit.shouldYieldStale(distTilesToGhost = 3.0, ghostVisible = false, moving = true, inRange = true))
    assert( ! DarkTemplarPursuit.shouldYieldStale(distTilesToGhost = 0.0, ghostVisible = true, moving = true, inRange = true))
  }

  test("a contactless hunter past the band rejoins a fighting squad") {
    assert(DarkTemplarPursuit.shouldRejoinSquad(distTilesToSquad = 14.01, squadFighting = true, hasLocalContact = false))
    assert( ! DarkTemplarPursuit.shouldRejoinSquad(distTilesToSquad = 14.0, squadFighting = true, hasLocalContact = false))
    assert( ! DarkTemplarPursuit.shouldRejoinSquad(distTilesToSquad = 40.0, squadFighting = false, hasLocalContact = false))
    assert( ! DarkTemplarPursuit.shouldRejoinSquad(distTilesToSquad = 40.0, squadFighting = true, hasLocalContact = true))
  }

  test("a dropped ghost stays dropped until re-seen") {
    val unitId = 901
    val ghostId = 902
    // Fresh contact, far away: walking, not dropped.
    assert( ! DarkTemplarPursuit.ghostDropped(unitId, ghostId, arrivedUnseen = false, recentlySeen = true))
    // Walked blind past the fresh window: still walking, not dropped.
    assert( ! DarkTemplarPursuit.ghostDropped(unitId, ghostId, arrivedUnseen = false, recentlySeen = false))
    // Arrival-to-nothing: dropped.
    assert(DarkTemplarPursuit.ghostDropped(unitId, ghostId, arrivedUnseen = true, recentlySeen = false))
    // Same fix one frame later, backed off past the radius: stays dropped.
    assert(DarkTemplarPursuit.ghostDropped(unitId, ghostId, arrivedUnseen = false, recentlySeen = false))
    // Re-sighted: released, huntable again.
    assert( ! DarkTemplarPursuit.ghostDropped(unitId, ghostId, arrivedUnseen = false, recentlySeen = true))
  }
}
