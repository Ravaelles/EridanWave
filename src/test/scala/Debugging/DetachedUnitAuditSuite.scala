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

  test("push divergence wraps to 0..180 and flags only active divergent pushes") {
    assert(DetachedUnitAudit.divergenceThresholdDeg == 30.0)
    assert(DetachedUnitAudit.angleDivergenceDeg(0.0, 0.0) == 0.0)
    assert(Math.abs(DetachedUnitAudit.angleDivergenceDeg(0.0, Math.PI) - 180.0) < 0.001)
    // wrap: -170deg vs +170deg are twenty degrees apart, not 340
    val neg = -170.0 * Math.PI / 180.0
    val pos = 170.0 * Math.PI / 180.0
    assert(Math.abs(DetachedUnitAudit.angleDivergenceDeg(neg, pos) - 20.0) < 0.001)
    assert(Math.abs(DetachedUnitAudit.angleDivergenceDeg(0.0, Math.PI / 6.0) - 30.0) < 0.001)
    // an override needs a live push AND divergence beyond the threshold
    assert( ! DetachedUnitAudit.pushOverrides(pushActive = false, divergenceDeg = 179.0))
    assert( ! DetachedUnitAudit.pushOverrides(pushActive = true, divergenceDeg = 30.0))
    assert(DetachedUnitAudit.pushOverrides(pushActive = true, divergenceDeg = 30.1))
  }
}
