package Debugging

import org.scalatest.funsuite.AnyFunSuite

class DetachedUnitAuditSuite extends AnyFunSuite {

  test("detached means holding, beyond one tile from ally edge and from slot") {
    assert(DetachedUnitAudit.allyEdgeTiles == 1.0)
    assert(DetachedUnitAudit.slotTiles == 1.0)
    assert(DetachedUnitAudit.sampleEveryFrames == 5)
    // dressed: close to an ally and to the slot
    assert( ! DetachedUnitAudit.isDetached(nearestAllyEdgePx = 10.0, slotDistancePx = 10.0, holdingFormation = true))
    // exactly one tile is not beyond one tile (either axis)
    assert( ! DetachedUnitAudit.isDetached(nearestAllyEdgePx = 32.0, slotDistancePx = 200.0, holdingFormation = true))
    assert( ! DetachedUnitAudit.isDetached(nearestAllyEdgePx = 200.0, slotDistancePx = 32.0, holdingFormation = true))
    // torn away on both axes while the hold forbids breaking: flagged
    assert(DetachedUnitAudit.isDetached(nearestAllyEdgePx = 33.0, slotDistancePx = 33.0, holdingFormation = true))
    assert(DetachedUnitAudit.isDetached(nearestAllyEdgePx = 160.0, slotDistancePx = 320.0, holdingFormation = true))
    // after a legal break (hold released) the same geometry is combat, not detachment
    assert( ! DetachedUnitAudit.isDetached(nearestAllyEdgePx = 160.0, slotDistancePx = 320.0, holdingFormation = false))
  }
}
