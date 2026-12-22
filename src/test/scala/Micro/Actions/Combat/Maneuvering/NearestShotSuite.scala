package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class NearestShotSuite extends AnyFunSuite {

  test("pick returns the best-ranked candidate, empty when nobody is hittable") {
    val near = Pixel(10, 0)
    val far = Pixel(100, 0)
    assert(NearestShot.pick(Seq(near, far), (p: Pixel) => p.x.toDouble).contains(near))
    assert(NearestShot.pick(Seq(far, near), (p: Pixel) => p.x.toDouble).contains(near))
    assert(NearestShot.pick(Seq.empty[Pixel], (p: Pixel) => p.x.toDouble).isEmpty)
  }
}
