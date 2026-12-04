package Debugging.Visualizations.Views.Micro

import org.scalatest.funsuite.AnyFunSuite

/**
 * Full-log focus: the oldest dragoon by unit id plus the combat unit
 * nearest the foe own the full readout; everyone else shows one gray
 * behavior line. The view feeds live units, the kernel stays game-free.
 */
class HudFocusSuite extends AnyFunSuite {

  private def hull(id: Int, dragoon: Boolean = false, combat: Boolean = true, foePx: Double = 0.0): HudFocus.Hull =
    HudFocus.Hull(id, dragoon, combat, foePx)

  test("the oldest dragoon and the nearest fighter own the readout") {
    val focus = HudFocus.pickFocus(Seq(
      hull(74, dragoon = true, foePx = 300.0),
      hull(51, dragoon = true, foePx = 100.0),
      hull(90, foePx = 50.0),
      hull(91, foePx = 400.0)))
    assert(focus == Set(51, 90))
  }

  test("one hull can own both seats") {
    val focus = HudFocus.pickFocus(Seq(hull(74, dragoon = true, foePx = 10.0)))
    assert(focus == Set(74))
  }

  test("no dragoons still focuses the nearest fighter, and vice versa") {
    assert(HudFocus.pickFocus(Seq(hull(90, foePx = 50.0), hull(91, foePx = 40.0))) == Set(91))
    assert(HudFocus.pickFocus(Seq(hull(74, dragoon = true, combat = false), hull(51, dragoon = true, combat = false))) == Set(51))
  }

  test("no hulls, no focus") {
    assert(HudFocus.pickFocus(Seq.empty) == Set.empty[Int])
  }
}
