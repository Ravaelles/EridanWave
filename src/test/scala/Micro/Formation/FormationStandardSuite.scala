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

  test("nobody inside the radius, or a degenerate mean on our own centroid, yields no anchor") {
    assert(FormationStandard.threatCentroid(origin, Seq.empty).isEmpty)
    assert(FormationStandard.threatCentroid(origin, Seq(Pixel(620, 320))).isEmpty)
    assert(FormationStandard.threatCentroid(origin, Seq(Pixel(160, 320), Pixel(480, 320))).isEmpty)
  }
}
