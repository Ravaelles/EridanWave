package Micro.Formation

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class FormationStandardSuite extends AnyFunSuite {

  test("the enemy anchor is the mean of the five nearest warriors inside eleven tiles") {
    val centroid = Pixel(0, 0)
    val foes = Seq(Pixel(3200, 0), Pixel(320, 0), Pixel(352, 0), Pixel(320, 32), Pixel(288, 0), Pixel(352, 32))
    // five nearest inside 11 tiles (352px): 320,352,288,320x32,352x32 -> mean x=320 (3200 ignored, 352x32 is 5th/6th by distance)
    val mean = FormationStandard.meanOfNearest(centroid, foes).get
    assert(math.abs(mean.x - 320) <= 32)
    assert(mean.y >= 0 && mean.y <= 32)
    // beyond eleven tiles nobody counts
    assert(FormationStandard.meanOfNearest(centroid, Seq(Pixel(400, 0))).isEmpty)
    assert(FormationStandard.meanOfNearest(centroid, Seq.empty).isEmpty)
    // fewer than five: mean of what exists
    assert(FormationStandard.meanOfNearest(centroid, Seq(Pixel(100, 0), Pixel(300, 0))).contains(Pixel(200, 0)))
  }

  test("the apex sits at the exact radius on the anchor-to-pack bearing") {
    assert(FormationStandard.apexPointAtRadius(Pixel(0, 0), Pixel(320, 0), radiusPx = 320.0) == Pixel(320, 0))
    assert(FormationStandard.apexPointAtRadius(Pixel(320, 0), Pixel(0, 0), radiusPx = 320.0) == Pixel(0, 0))
    assert(FormationStandard.apexPointAtRadius(Pixel(0, 320), Pixel(0, 0), radiusPx = 320.0) == Pixel(0, 0))
    val diagonal = FormationStandard.apexPointAtRadius(Pixel(0, 0), Pixel(300, 400), radiusPx = 500.0)
    // fastAtan2 is approximate: allow a few percent of radius
    assert(math.abs(diagonal.pixelDistance(Pixel(0, 0)) - 500.0) < 25.0)
    assert(diagonal.x > 0 && diagonal.y > 0)
  }
}
