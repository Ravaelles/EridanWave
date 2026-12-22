package Debugging

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class CameraSuite extends AnyFunSuite {

  test("medoid is the point closest to all others") {
    // cross shape: center wins over every arm tip
    val cross = Seq(Pixel(0, 0), Pixel(100, 0), Pixel(-100, 0), Pixel(0, 100), Pixel(0, -100))
    assert(Camera.medoidIndex(cross).contains(0))
    // line: middle unit is the medoid
    val line = Seq(Pixel(0, 0), Pixel(320, 0), Pixel(640, 0), Pixel(960, 0))
    assert(Camera.medoidIndex(line).contains(1) || Camera.medoidIndex(line).contains(2))
    // the two middle points tie; either is a valid medoid, arms never are
    val tri = Seq(Pixel(0, 0), Pixel(96, 0), Pixel(192, 0))
    assert(Camera.medoidIndex(tri).contains(1))
    // single unit is its own medoid; empty pool has none
    assert(Camera.medoidIndex(Seq(Pixel(10, 10))).contains(0))
    assert(Camera.medoidIndex(Seq.empty).isEmpty)
  }

  test("start centering fires once per UMS game and only with a medoid") {
    assert(Camera.shouldCenterAtStart(umsMode = true, alreadyCentered = false, hasMedoid = true))
    assert( ! Camera.shouldCenterAtStart(umsMode = true, alreadyCentered = true, hasMedoid = true))
    assert( ! Camera.shouldCenterAtStart(umsMode = true, alreadyCentered = false, hasMedoid = false))
    assert( ! Camera.shouldCenterAtStart(umsMode = false, alreadyCentered = false, hasMedoid = true))
  }
}
