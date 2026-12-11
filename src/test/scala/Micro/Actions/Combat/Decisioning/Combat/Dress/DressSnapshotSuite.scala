package Micro.Actions.Combat.Decisioning.Combat.Dress

import org.scalatest.funsuite.AnyFunSuite

class DressSnapshotSuite extends AnyFunSuite {

  test("a drilling pack dresses toward a tracked foe past the latch") {
    // Owner order: slots own the drill approach instead of the terminus
    // walk - the line arrives formed instead of as a terminus blob. Blind packs
    // keep the march: with no tracked foe there is no arc to dress on.
    assert(DressSnapshot.dressesDrillApproach(dressLatched = true, drilling = false, trackedFoe = false))
    assert(DressSnapshot.dressesDrillApproach(dressLatched = false, drilling = true, trackedFoe = true))
    assert(DressSnapshot.dressesDrillApproach(dressLatched = true, drilling = true, trackedFoe = true))
    assert( ! DressSnapshot.dressesDrillApproach(dressLatched = false, drilling = false, trackedFoe = true))
    assert( ! DressSnapshot.dressesDrillApproach(dressLatched = false, drilling = true, trackedFoe = false))
    assert( ! DressSnapshot.dressesDrillApproach(dressLatched = false, drilling = false, trackedFoe = false))
  }
}
