package Debugging

import org.scalatest.funsuite.AnyFunSuite

class CherryVisSuite extends AnyFunSuite {

  test("trend sparkline renders levels, downsamples long series, and stays flat on constant input") {
    // End-of-game trend lines: the collapse moment should read off
    // the cliffs in a plain log (owner order 2026-12-24).
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq.empty).isEmpty)
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(5, 5, 5)) == "▄▄▄")
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(0, 10)) == "▁█")
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(0, 5, 10)) == "▁▅█")
    // long series downsamples to the requested width by bucket means
    val long = (0 until 120).map(i => i)
    val spark = Debugging.CherryVis.CherryVis.sparkline(long, width = 60)
    assert(spark.length == 60)
    assert(spark.startsWith("▁") && spark.endsWith("█"))
    // a mid-game cliff survives downsampling as the low plateau
    val cliff = Seq.fill(60)(100) ++ Seq.fill(60)(0)
    val cliffSpark = Debugging.CherryVis.CherryVis.sparkline(cliff, width = 60)
    assert(cliffSpark.startsWith("█") && cliffSpark.endsWith("▁"))
  }

  test("buildings never record a first-seen (owner order)") {
    assert( ! Debugging.CherryVis.CherryVis.shouldRecordFirstSeen(isBuilding = true))
    assert(Debugging.CherryVis.CherryVis.shouldRecordFirstSeen(isBuilding = false))
  }

  test("deferred records re-defer inside the walk-out radius, capped") {
    assert(Debugging.CherryVis.CherryVis.firstSeenWalkoutPx == 25)
    assert(Debugging.CherryVis.CherryVis.firstSeenMaxDeferFrames == 240)
    // still at the producer crowd point: re-defer
    assert(Debugging.CherryVis.CherryVis.shouldRedefer(distanceSquaredFromDeferPx = 0, framesSinceDefer = 7))
    assert(Debugging.CherryVis.CherryVis.shouldRedefer(distanceSquaredFromDeferPx = 624, framesSinceDefer = 239))
    // walked out 25px or more: record now
    assert( ! Debugging.CherryVis.CherryVis.shouldRedefer(distanceSquaredFromDeferPx = 625, framesSinceDefer = 7))
    // cap reached: record anyway rather than vanish
    assert( ! Debugging.CherryVis.CherryVis.shouldRedefer(distanceSquaredFromDeferPx = 0, framesSinceDefer = 240))
  }
}
