package Information.Battles.Types

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class GroupCentroidSuite extends AnyFunSuite {

  test("no hulls elect no anchor") {
    assert(GroupCentroid.medianAnchor(Vector.empty) == None)
  }

  test("a lone hull anchors the pack") {
    assert(GroupCentroid.medianAnchor(Vector((7, Pixel(100, 100)))) == Some(7))
  }

  test("a sprinting vanguard never drags the anchor after itself") {
    // Four hulls hold the line, one sprints ahead: the median sits
    // with the line, and the nearest hull to it anchors - never the
    // vanguard a mean would chase.
    val line = Vector(
      (1, Pixel(0, 0)),
      (2, Pixel(32, 0)),
      (3, Pixel(64, 0)),
      (4, Pixel(96, 0)),
      (5, Pixel(2000, 0)))
    assert(GroupCentroid.medianAnchor(line) == Some(3))
  }

  test("ties break toward the lower id, deterministically") {
    // Both blades stand equidistant from the marginal median -
    // the lower id anchors regardless of input order.
    val pair = Vector((9, Pixel(0, 0)), (4, Pixel(64, 0)), (5, Pixel(32, 100)))
    assert(GroupCentroid.medianAnchor(pair) == Some(4))
    assert(GroupCentroid.medianAnchor(pair.reverse) == Some(4))
  }

  test("the pack holds its anchor thirty frames, then re-elects") {
    assert(GroupCentroid.medianAnchorFrames == 30)
    assert( ! GroupCentroid.anchorDue(0))
    assert( ! GroupCentroid.anchorDue(29))
    assert(GroupCentroid.anchorDue(30))
    assert(GroupCentroid.anchorDue(300))
  }
}
