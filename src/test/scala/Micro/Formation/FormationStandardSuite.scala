package Micro.Formation

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class FormationStandardSuite extends AnyFunSuite {

  private val origin = Pixel(320, 320)

  test("the threat centroid averages the enemy front line inside eight tiles") {
    assert(FormationStandard.threatCentroidRadiusTiles == 8.0)
    val frontLine = Seq(Pixel(192, 512), Pixel(256, 512), Pixel(320, 512), Pixel(384, 512))
    // mean x = (192+256+320+384)/4 = 288 - the line's center, not the
    // single nearest hull (320,512) the old anchor picked
    assert(FormationStandard.threatCentroid(origin, frontLine).contains(Pixel(288, 512)))
    assert(FormationStandard.threatCentroid(origin, Seq(Pixel(320, 512))).contains(Pixel(320, 512)))
  }

  test("one skewed enemy dilutes into the mass instead of rotating the arc") {
    val frontLine = Seq(Pixel(192, 512), Pixel(256, 512), Pixel(320, 512), Pixel(384, 512))
    val skewed = Pixel(512, 320)
    val centroid = FormationStandard.threatCentroid(origin, frontLine :+ skewed).get
    // mean of five: x = 1664/5 = 332, y = 2368/5 = 473 - pulled toward
    // the outlier but still facing the line, where the old nearest
    // anchor could pick the skewed hull outright
    assert(centroid == Pixel(332, 473))
    assert(centroid != skewed)
  }

  test("the medoid is the median unit of the pack, immune to outliers") {
    // five hulls in a line: the middle one is the medoid
    val line = Seq(Pixel(0, 0), Pixel(32, 0), Pixel(64, 0), Pixel(96, 0), Pixel(128, 0))
    assert(FormationStandard.medoid(line).contains(Pixel(64, 0)))
    // a far straggler drags a mean but not the medoid
    val withStraggler = line :+ Pixel(1280, 0)
    assert(FormationStandard.medoid(withStraggler).contains(Pixel(64, 0)))
    assert(FormationStandard.medoid(Seq(Pixel(7, 7))).contains(Pixel(7, 7)))
    assert(FormationStandard.medoid(Seq.empty).isEmpty)
  }

  test("the enemy anchor is the medoid of the four nearest warriors") {
    val centroid = Pixel(0, 0)
    // four near enemies in a clump + one far flank outlier: the far
    // one never enters the average, the medoid sits in the clump
    val foes = Seq(Pixel(3200, 0), Pixel(320, 0), Pixel(352, 0), Pixel(320, 32), Pixel(288, 0))
    assert(FormationStandard.enemyMedoid(centroid, foes).contains(Pixel(320, 0)))
    assert(FormationStandard.enemyMedoid(centroid, Seq.empty).isEmpty)
    assert(FormationStandard.enemyMedoid(centroid, Seq(Pixel(100, 0))).contains(Pixel(100, 0)))
  }

  test("the apex sits at the closing radius from the enemy, not a pace step ahead") {
    // path tiles at 100/200/300px from the face; the rank wants 210px
    assert(FormationStandard.apexIndexForRadius(Seq(100.0, 200.0, 300.0), targetRadiusPx = 210.0).contains(1))
    assert(FormationStandard.apexIndexForRadius(Seq(100.0, 200.0, 300.0), targetRadiusPx = 50.0).contains(0))
    assert(FormationStandard.apexIndexForRadius(Seq(100.0, 200.0, 300.0), targetRadiusPx = 999.0).contains(2))
    assert(FormationStandard.apexIndexForRadius(Seq.empty, targetRadiusPx = 100.0).isEmpty)
  }

  test("the closing apex sits at the exact radius on the anchor-to-pack bearing") {
    // due east, and the 3-4-5 diagonal, both land at the asked radius
    assert(FormationStandard.apexPointAtRadius(Pixel(0, 0), Pixel(320, 0), radiusPx = 320.0) == Pixel(320, 0))
    val diagonal = FormationStandard.apexPointAtRadius(Pixel(0, 0), Pixel(300, 400), radiusPx = 500.0)
    // fastAtan2 is approximate: allow a few percent of radius
    assert(math.abs(diagonal.pixelDistance(Pixel(0, 0)) - 500.0) < 25.0)
    assert(diagonal.x > 0 && diagonal.y > 0)
  }

  test("nobody inside the radius, or a degenerate mean on our own centroid, yields no anchor") {
    assert(FormationStandard.threatCentroid(origin, Seq.empty).isEmpty)
    assert(FormationStandard.threatCentroid(origin, Seq(Pixel(620, 320))).isEmpty)
    assert(FormationStandard.threatCentroid(origin, Seq(Pixel(160, 320), Pixel(480, 320))).isEmpty)
  }
}
