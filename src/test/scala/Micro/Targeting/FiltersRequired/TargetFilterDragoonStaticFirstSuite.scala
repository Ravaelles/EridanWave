package Micro.Targeting.FiltersRequired

import org.scalatest.funsuite.AnyFunSuite

class TargetFilterDragoonStaticFirstSuite extends AnyFunSuite {

  test("a dragoon with a gun in reach shoots the gun, not far masons") {
    // Owner order, BetaStar grind: dragoons past the wall kept chewing
    // workers while the cannon next to them kept firing - the gun
    // outranks every mason past a tile and a half.
    assert(TargetFilterDragoonStaticFirst.workerFreeTiles == 1.5)
    assert(TargetFilterDragoonStaticFirst.workerClose(1.5))
    assert( ! TargetFilterDragoonStaticFirst.workerClose(1.51))
    assert(TargetFilterDragoonStaticFirst.workerVetoed(isDragoon = true, vsZergProtoss = true, staticInRange = true, targetIsWorker = true, workerTiles = 5.0))
    assert( ! TargetFilterDragoonStaticFirst.workerVetoed(isDragoon = true, vsZergProtoss = true, staticInRange = true, targetIsWorker = false, workerTiles = 5.0))
    assert( ! TargetFilterDragoonStaticFirst.workerVetoed(isDragoon = true, vsZergProtoss = true, staticInRange = true, targetIsWorker = true, workerTiles = 1.5))
    assert( ! TargetFilterDragoonStaticFirst.workerVetoed(isDragoon = true, vsZergProtoss = true, staticInRange = true, targetIsWorker = true, workerTiles = 0.0))
  }

  test("other units, matchups and gunless fields keep today's picks") {
    assert( ! TargetFilterDragoonStaticFirst.workerVetoed(isDragoon = false, vsZergProtoss = true, staticInRange = true, targetIsWorker = true, workerTiles = 5.0))
    assert( ! TargetFilterDragoonStaticFirst.workerVetoed(isDragoon = false, vsZergProtoss = false, staticInRange = true, targetIsWorker = true, workerTiles = 5.0))
    assert( ! TargetFilterDragoonStaticFirst.workerVetoed(isDragoon = true, vsZergProtoss = true, staticInRange = false, targetIsWorker = true, workerTiles = 5.0))
  }
}
