package ProxyBwapi

import org.scalatest.funsuite.AnyFunSuite

class ConvertBWAPISuite extends AnyFunSuite {

  private val eps = 1e-9

  test("bwapi north reads as math north (1Drag_v_1Zeal facing forensics)") {
    // BWAPI counts zero at north, clockwise; math counts zero at east
    // through atan2 on screen pixels (y down). North is up-screen, so
    // a foe facing north reads -pi/2, normalized to 3pi/2. A foe
    // charging us head-on must read inside the facing cone - with the
    // sign flipped every chase reads perpendicular instead.
    assert(math.abs(ConvertBWAPI.angle(0.0) - 3 * Math.PI / 2) < eps)
  }

  test("bwapi east reads as math east") {
    assert(math.abs(ConvertBWAPI.angle(Math.PI / 2) - 0.0) < eps)
  }

  test("bwapi south reads as math south") {
    assert(math.abs(ConvertBWAPI.angle(Math.PI) - Math.PI / 2) < eps)
  }

  test("bwapi west reads as math west") {
    assert(math.abs(ConvertBWAPI.angle(3 * Math.PI / 2) - Math.PI) < eps)
  }
}
