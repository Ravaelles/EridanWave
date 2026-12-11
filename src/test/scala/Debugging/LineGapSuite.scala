package Debugging

import org.scalatest.funsuite.AnyFunSuite

class LineGapSuite extends AnyFunSuite {

  test("empty sky reads zero") {
    assert(LineGap.stats(Seq.empty) == (0.0, 0.0, 0.0))
  }

  test("a formed line reads no deviation") {
    assert(LineGap.stats(Seq(5.0, 5.0, 5.0, 5.0)) == (5.0, 0.0, 0.0))
  }

  test("a split line reads its spread") {
    val (mean, devSum, maxDev) = LineGap.stats(Seq(4.0, 4.0, 8.0, 8.0))
    assert(mean == 6.0)
    assert(devSum == 8.0)
    assert(maxDev == 2.0)
  }

  test("one straggler dominates the worst deviation") {
    val (mean, devSum, maxDev) = LineGap.stats(Seq(5.0, 5.0, 5.0, 9.0))
    assert(mean == 6.0)
    assert(devSum == 6.0)
    assert(maxDev == 3.0)
  }

  test("the forming window is three seconds, the readout every twenty frames") {
    assert(LineGap.formingWindowFrames == 72)
    assert(LineGap.displayCadenceFrames == 20)
  }

  test("first shot reads mean and true deviation of the firing line") {
    // Owner order: at the first ordered volley the batch compares mean
    // foe gap and its standard deviation - a thin rank at range reads
    // small on both, a clump reads far with a wide spread.
    assert(LineGap.firstShotStats(Seq.empty) == (0.0, 0.0))
    assert(LineGap.firstShotStats(Seq(5.0, 5.0, 5.0, 5.0)) == (5.0, 0.0))
    val (mean, stddev) = LineGap.firstShotStats(Seq(4.0, 4.0, 8.0, 8.0))
    assert(mean == 6.0)
    assert(stddev == 2.0)
    val (mean2, stddev2) = LineGap.firstShotStats(Seq(5.0, 5.0, 5.0, 9.0))
    assert(mean2 == 6.0)
    assert(math.abs(stddev2 - math.sqrt(3.0)) < 0.001)
  }
}
