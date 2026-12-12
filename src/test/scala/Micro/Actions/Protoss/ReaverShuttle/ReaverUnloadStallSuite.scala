package Micro.Actions.Protoss.ReaverShuttle

import org.scalatest.funsuite.AnyFunSuite

class ReaverUnloadStallSuite extends AnyFunSuite {

  test("a loaded hull parked with a shot gets out instead of riding out the clock") {
    // Owner order: twenty seconds still loaded and still, with something
    // hittable from the ramp, means the doors are never opening - the
    // hull gets out and fights. Moving rides and fresh boardings keep
    // their own legs; only the parked wait trips the wire.
    assert(BeReaver.unloadStallFrames == 480)
    assert( ! BeReaver.shouldForceUnload(stillFrames = 479))
    assert(BeReaver.shouldForceUnload(stillFrames = 480))
    assert(BeReaver.shouldForceUnload(stillFrames = 4000))
  }
}
