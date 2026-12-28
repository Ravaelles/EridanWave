package Debugging

import org.scalatest.funsuite.AnyFunSuite

class CherryVisSuite extends AnyFunSuite {

  test("trend sparkline renders levels, downsamples long series, and stays flat on constant input") {
    // End-of-game trend lines: the collapse moment should read off
    // the cliffs in a plain log (owner order 2026-12-24).
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq.empty).isEmpty)
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(5, 5, 5)) == "===")
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(0, 10)) == ".@")
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(0, 5, 10)) == ".+@")
    // long series downsamples to the requested width by bucket means
    val long = (0 until 120).map(i => i)
    val spark = Debugging.CherryVis.CherryVis.sparkline(long, width = 60)
    assert(spark.length == 60)
    assert(spark.startsWith(".") && spark.endsWith("@"))
    // a mid-game cliff survives downsampling as the low plateau
    val cliff = Seq.fill(60)(100) ++ Seq.fill(60)(0)
    val cliffSpark = Debugging.CherryVis.CherryVis.sparkline(cliff, width = 60)
    assert(cliffSpark.startsWith("@") && cliffSpark.endsWith("."))
  }

  test("trend files carry the sampled series verbatim") {
    val frames = Seq(0, 24, 48)
    val supply = Seq(4, 12, 91)
    val army = Seq(100, 140, 358)
    val minerals = Seq(50, 112, 417)
    assert(Debugging.CherryVis.CherryVis.trendCsv(frames, supply, army, minerals) ==
      "frame,supplyUsed200,armyStrengthUnits,minerals\n0,4,100,50\n24,12,140,112\n48,91,358,417\n")
    assert(Debugging.CherryVis.CherryVis.trendJson(frames, supply, army, minerals) ==
      """{"frames":[0,24,48],"supplyUsed200":[4,12,91],"armyStrengthUnits":[100,140,358],"minerals":[50,112,417]}""")
  }

  test("sparkline survives a non-positive width instead of crashing on empty buckets") {
    // Review fix: width 0 left bucketed empty and .min threw.
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(0, 10), width = 0) == "=")
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(0, 10), width = -3) == "=")
    assert(Debugging.CherryVis.CherryVis.sparkline(Seq(7, 7, 7), width = 0).length == 1)
  }

  test("sampling is due every 24 frames but never twice for one frame number") {
    // Paused onFrame repeats the frame: the second read must not sample.
    assert(Debugging.CherryVis.CherryVis.samplingDue(0, None))
    assert(Debugging.CherryVis.CherryVis.samplingDue(48, Some(24)))
    assert( ! Debugging.CherryVis.CherryVis.samplingDue(48, Some(48)))
    assert( ! Debugging.CherryVis.CherryVis.samplingDue(49, Some(48)))
    assert( ! Debugging.CherryVis.CherryVis.samplingDue(47, None))
  }

  test("trend PNG bytes are a real PNG for one-sample and multi-sample series") {
    def isPng(bytes: Array[Byte]): Boolean =
      bytes.length > 8 && bytes(0) == 0x89.toByte && bytes(1) == 'P'.toByte && bytes(2) == 'N'.toByte && bytes(3) == 'G'.toByte
    assert(isPng(Debugging.CherryVis.CherryVis.trendPngBytes(Seq(10), Seq(100))))
    assert(isPng(Debugging.CherryVis.CherryVis.trendPngBytes(Seq(0, 50, 10), Seq(100, 200, 30))))
    assert(isPng(Debugging.CherryVis.CherryVis.trendPngBytes(Seq.empty, Seq.empty)))
    // Shared-scale render (review fix): a supply series pinned at
    // the axis maximum draws its point AT the top gridline on the
    // first pixel column - decode and check the actual pixel, not
    // just the signature (an inverted axis would pass isPng).
    val img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(
      Debugging.CherryVis.CherryVis.trendPngBytes(Seq(100), Seq(0))))
    val topPixel = img.getRGB(60, 36) & 0xFFFFFF
    assert(topPixel == ((37 << 16) | (99 << 8) | 235), s"expected supply blue at axis top, got ${topPixel.toHexString}")
    // kernel edges: negative inputs clamp to the minimum axis,
    // zero axis still yields the 0 tick
    assert(Debugging.CherryVis.CherryVis.sharedAxisMax(supplyMax = -1, armyMax = 0) == 100)
    assert(Debugging.CherryVis.CherryVis.yAxisTicks(axisMax = 0) == Seq(0))
  }

  test("the tall supply chart renders ten readable rows, area-filled") {
    // Owner order 2026-12-26: supply only, ten text rows tall.
    val chart = Debugging.CherryVis.CherryVis.sparklineTall(Seq(0, 100), rows = 10, width = 60)
    assert(chart.size == 10)
    assert(chart.forall(_.length == 2))
    // rising series: bottom row full, top row only at the right edge
    assert(chart.last == "##")
    assert(chart.head == ".#")
    // flat series: level rows/2, area-filled below it (bottom six rows)
    val flat = Debugging.CherryVis.CherryVis.sparklineTall(Seq(50, 50, 50), rows = 10)
    assert(flat.last == "###")
    assert(flat.head == "...")
    assert(flat.count(_.contains('#')) == 6)
    // empty / degenerate reads stay empty
    assert(Debugging.CherryVis.CherryVis.sparklineTall(Seq.empty).isEmpty)
    assert(Debugging.CherryVis.CherryVis.sparklineTall(Seq(1, 2), rows = 0).isEmpty)
    // long series downsamples to the requested width per row
    val long = Debugging.CherryVis.CherryVis.sparklineTall((0 until 240).map(i => i % 97), rows = 10, width = 60)
    assert(long.size == 10 && long.forall(_.length == 60))
  }

  test("half-minute ticks mark every thirty seconds of chart width") {
    // Owner order 2026-12-26: x-axis labels every half minute.
    // 120s over 60 cols: ticks at 30/60/90/120s -> cols 15/30/45/59(clamped)
    val ticks = Debugging.CherryVis.CherryVis.halfMinuteTicks(totalSeconds = 120, width = 60)
    assert(ticks.length == 60)
    assert(ticks(15) == '|' && ticks(30) == '|' && ticks(45) == '|' && ticks(59) == '|')
    assert(ticks.count(_ == '|') == 4)
    // short games: no half minute reached, no ticks (but still sized)
    val short = Debugging.CherryVis.CherryVis.halfMinuteTicks(totalSeconds = 20, width = 60)
    assert(short.length == 60 && !short.contains('|'))
    assert(Debugging.CherryVis.CherryVis.halfMinuteTicks(totalSeconds = 0).isEmpty)
  }

  test("PNG x labels step every thirty seconds, widening on narrow plots") {
    assert(Debugging.CherryVis.CherryVis.xAxisLabelSeconds(totalSeconds = 0, plotWidthPx = 1120) == Seq(0))
    assert(Debugging.CherryVis.CherryVis.xAxisLabelSeconds(totalSeconds = 90, plotWidthPx = 1120) == Seq(0, 30, 60, 90))
    // 30 min on 1120px: 30s spacing = 19px, 60s = 37px, both < 44
    // -> step widens to 90s (56px)
    val long = Debugging.CherryVis.CherryVis.xAxisLabelSeconds(totalSeconds = 1800, plotWidthPx = 1120)
    assert(long.head == 0 && long(1) == 90 && long.last == 1800)
  }

  test("trend png y axis: shared scale ceilinged to 100-unit ticks with labels (owner order 2026-12-28)") {
    assert(Debugging.CherryVis.CherryVis.trendYTick == 100)
    assert(Debugging.CherryVis.CherryVis.sharedAxisMax(supplyMax = 0, armyMax = 0) == 100)
    assert(Debugging.CherryVis.CherryVis.sharedAxisMax(supplyMax = 200, armyMax = 100) == 200)
    assert(Debugging.CherryVis.CherryVis.sharedAxisMax(supplyMax = 190, armyMax = 853) == 900)
    assert(Debugging.CherryVis.CherryVis.sharedAxisMax(supplyMax = 100, armyMax = 100) == 100)
    assert(Debugging.CherryVis.CherryVis.sharedAxisMax(supplyMax = 101, armyMax = 0) == 200)
    assert(Debugging.CherryVis.CherryVis.yAxisTicks(axisMax = 300) == Seq(0, 100, 200, 300))
    assert(Debugging.CherryVis.CherryVis.yAxisTicks(axisMax = 100) == Seq(0, 100))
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
