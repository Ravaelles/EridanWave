package Tactic.Corsair

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class CorsairRangedFleeSuite extends AnyFunSuite {

  private val own = Pixel(1000, 1000)

  test("the run bends off guns inside ten tiles, never further ones") {
    assert(CorsairRangedFlee.fleeFocusTiles == 10.0)
    assert(CorsairRangedFlee.fleeFocus(own, Seq(Pixel(1000 + 320, 1000))).isDefined)
    assert(CorsairRangedFlee.fleeFocus(own, Seq(Pixel(1000 + 321, 1000))).isEmpty)
    assert(CorsairRangedFlee.fleeFocus(own, Seq.empty).isEmpty)
  }

  test("at most the three nearest guns bend the run") {
    // Owner order: the escape runs straight off the centroid of up to
    // three nearest attack-capable foes - a distant fourth never drags
    // it sideways.
    assert(CorsairRangedFlee.fleeFocusFoes == 3)
    val three = Seq(Pixel(1320, 1000), Pixel(1000, 1320), Pixel(680, 1000))
    val four = three :+ Pixel(1000, 680)
    assert(CorsairRangedFlee.fleeFocus(own, three) == CorsairRangedFlee.fleeFocus(own, four))
  }

  test("nearer guns outrank further ones for the three slots") {
    val near = Pixel(1100, 1000)
    val far = Pixel(1300, 1000)
    val fillers = Seq(Pixel(1000, 1100), Pixel(1000, 900))
    // With two fillers plus near the focus ignores the far gun.
    assert(CorsairRangedFlee.fleeFocus(own, Seq(near, far) ++ fillers) ==
      CorsairRangedFlee.fleeFocus(own, Seq(near) ++ fillers))
  }

  test("the focus is the centroid of the focused guns") {
    // Symmetric pair: the centroid sits between them, the run bends
    // straight off the middle instead of either gun.
    val focus = CorsairRangedFlee.fleeFocus(own, Seq(Pixel(1320, 1000), Pixel(680, 1000)))
    assert(focus.contains(Pixel(1000, 1000)))
  }
}
