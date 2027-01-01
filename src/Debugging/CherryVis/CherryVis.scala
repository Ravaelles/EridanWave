package Debugging.CherryVis

import Lifecycle.With
import Mathematics.Points.Pixel
import ProxyBwapi.UnitInfo.UnitInfo
import cherryvis.{GameSummary, GameTrace}

import scala.collection.mutable

/**
 * CherryVis trace facade: per-unit ownership/behavior history plus the viewer
 * trace file, written exactly once at game end.
 *
 * The format and the in-memory accumulation live in the dependency-free
 * `cherryvis` library (3rdparty/cherryvis); this object is the only bot-side
 * layer. It translates game objects to primitives (ids, names, frames) and
 * owns the output directory. When disabled, entry points return after a
 * flag read plus, for owner/behavior notes, one throttled probe check -
 * an untraced game pays that small constant, never trace work.
 */
object CherryVis {
  private val directoryName = "cherryvis_dir.rep.cvis"

  private var trace: GameTrace = new GameTrace
  private val lastOwner     = new mutable.HashMap[Int, String]
  private val lastOwnerRef  = new mutable.HashMap[Int, AnyRef]
  private val lastBehavior  = new mutable.HashMap[Int, String]
  private val lastBehaviorRef = new mutable.HashMap[Int, AnyRef]
  private val lastBoard     = new mutable.HashMap[String, String]
  private val lastDecision  = new mutable.HashMap[Int, String]
  private val knownUnits    = new mutable.HashSet[Int]
  private val rearmedUnits  = new mutable.HashSet[Int]
  private val pendingFirstSeenPixel = mutable.HashMap.empty[Int, Pixel]
  private val pendingFirstSeenFrame = mutable.HashMap.empty[Int, Int]
  private var lastStrategy  = ""

  // Sampled trend series (supply used + mobile army strength, every
  // 24 frames while the trace runs): backing store for trendLines.
  private val supplySeries = scala.collection.mutable.ArrayBuffer.empty[Int]
  private val armySeries   = scala.collection.mutable.ArrayBuffer.empty[Int]
  private val mineralSeries = scala.collection.mutable.ArrayBuffer.empty[Int]
  private val sampledFrames = scala.collection.mutable.ArrayBuffer.empty[Int]

  /** Trend sparkline (pure ints for the suite): downsample to width
    * by bucket means, scale min..max onto eight block levels. */
  private def bucketedMeans(values: Seq[Int], width: Int): Seq[Double] = {
    // A non-positive width still renders one bucket instead of
    // crashing on an empty bucketed/c.min (review fix).
    val w = math.max(1, width)
    if (values.size <= w) values.map(_.toDouble)
    else (0 until w).map { i =>
      val from = i * values.size / w
      val until = math.max(from + 1, (i + 1) * values.size / w)
      values.slice(from, until).map(_.toDouble).sum / (until - from)
    }
  }

  def sparkline(values: Seq[Int], width: Int = 60): String = {
    if (values.isEmpty) return ""

    val bucketed = bucketedMeans(values, width)
    val lo = bucketed.min
    val hi = bucketed.max
    // ASCII levels only: Wine stdout is not UTF-8 (block glyphs
    // render as '?' in bot.log - measured on the Crona verification).
    val levels = ".:-=+*#@"
    if (hi <= lo) "=" * bucketed.size
    else bucketed.map(v => levels(math.round((v - lo) / (hi - lo) * 7).toInt)).mkString
  }

  /** Tall trend chart (pure ints for the suite, owner order
    * 2026-12-26): the supply series as an area chart `rows` text
    * lines high, top row first, '#' filled below the curve, '.'
    * above. ASCII only (Wine stdout, same constraint as sparkline).
    * A flat series draws its line on the middle row. */
  def sparklineTall(values: Seq[Int], rows: Int = 10, width: Int = 60): Seq[String] = {
    if (values.isEmpty || rows <= 0) return Seq.empty

    val bucketed = bucketedMeans(values, width)
    val lo = bucketed.min
    val hi = bucketed.max
    def level(v: Double): Int =
      if (hi <= lo) rows / 2
      else math.round((v - lo) / (hi - lo) * (rows - 1)).toInt
    (0 until rows).map { r =>
      val threshold = rows - 1 - r
      bucketed.map(v => if (level(v) >= threshold) '#' else '.').mkString
    }
  }

  /** Sampling cadence (pure frames for the suite): every 24th frame,
    * at most once per frame number (paused onFrame repeats the same
    * frame and would otherwise duplicate rows unboundedly). */
  def samplingDue(frame: Int, lastSampledFrame: Option[Int]): Boolean =
    frame % 24 == 0 && !lastSampledFrame.contains(frame)

  /** Half-minute tick row (pure seconds for the suite, owner
    * order 2026-12-26): '|' at every 30s column of a `width`-wide
    * chart spanning totalSeconds - the text chart's x-axis. */
  def halfMinuteTicks(totalSeconds: Int, width: Int = 60): String = {
    if (totalSeconds <= 0 || width <= 0) return ""

    val ticks = (30 to totalSeconds by 30).map(sec =>
      math.min(width - 1, sec * width / totalSeconds)).toSet
    (0 until width).map(col => if (ticks.contains(col)) '|' else ' ').mkString
  }

  /** Y-axis tick step for trend.png, in units (owner order
    * 2026-12-28): labels every 100 so army-strength thresholds
    * (100 even, 120 weak-PvP, 500 forced-fight) read off the chart. */
  val trendYTick: Int = 100

  /** Shared Y-axis maximum (pure numbers for the suite): both
    * series draw on ONE true-value scale ceilinged to the tick -
    * no per-series normalization, so a line's height IS its value. */
  def sharedAxisMax(supplyMax: Int, armyMax: Int): Int = {
    val peak = math.max(trendYTick, math.max(supplyMax, armyMax))
    ((peak + trendYTick - 1) / trendYTick) * trendYTick
  }

  /** Y-axis tick values (pure numbers for the suite): every tick
    * from 0 to the axis maximum inclusive. */
  def yAxisTicks(axisMax: Int): Seq[Int] =
    (0 to axisMax by trendYTick).toSeq

  /** X-axis label seconds (pure numbers for the suite, owner order
    * 2026-12-26): labels every 30 seconds, widening the step when
    * the plot is too narrow for 30s spacing (min 44px per label). */
  def xAxisLabelSeconds(totalSeconds: Int, plotWidthPx: Int): Seq[Int] = {
    if (totalSeconds <= 0) return Seq(0)

    var step = 30
    while (step < totalSeconds && plotWidthPx.toDouble * step / totalSeconds < 44.0) step += 30
    (0 to totalSeconds by step).toSeq
  }

  /** End-of-game trend lines (display, owner order 2026-12-26):
    * the supply chart only, ten text rows tall (the army series
    * lives in trend.png beside the other trend files, two lines
    * on one chart), with a half-minute tick row under it. Empty
    * when nothing sampled. */
  def trendLines: Seq[String] =
    if (supplySeries.isEmpty) Seq.empty
    else {
      val totalSeconds = sampledFrames.lastOption.map(_ / 24).getOrElse(supplySeries.size)
      Seq(f"trend-supply min=${supplySeries.min} max=${supplySeries.max} (supply only; army strength is in trend.png)") ++
        sparklineTall(supplySeries) ++
        Seq(halfMinuteTicks(totalSeconds))
    }

  /** Trend CSV (pure rows for the suite): header + one row per sample. */
  def trendCsv(frames: Seq[Int], supply: Seq[Int], army: Seq[Int], minerals: Seq[Int]): String = {
    val rows = frames.indices.map(i => s"${frames(i)},${supply(i)},${army(i)},${minerals(i)}")
    ("frame,supplyUsed200,armyStrengthUnits,minerals" +: rows).mkString("\n") + "\n"
  }

  /** Trend JSON (pure arrays for the suite): one object, UTF-8 on disk. */
  def trendJson(frames: Seq[Int], supply: Seq[Int], army: Seq[Int], minerals: Seq[Int]): String =
    "{\"frames\":[" + frames.mkString(",") +
      "],\"supplyUsed200\":[" + supply.mkString(",") +
      "],\"armyStrengthUnits\":[" + army.mkString(",") +
      "],\"minerals\":[" + minerals.mkString(",") + "]}"

  /** End-of-game trend files (owner order): trend.csv / trend.json
    * (UTF-8 - block glyphs and labels survive, unlike Wine stdout)
    * plus trend.png, a two-line chart (supplyUsed200 blue,
    * ArmyStrengthUnits red, both on one shared true-value scale
    * with y-axis labels every 100 units) drawn with JDK
    * Graphics2D - no chart library, zero plugin weight.
    * Never throws into onEnd. */
  def writeTrendFiles(directory: String): Unit = {
    val dir = new java.io.File(directory)
    if (supplySeries.isEmpty || armySeries.isEmpty) {
      // No samples this game: do not leave the previous game's trend
      // files to be attributed to this one (same stale-file class as
      // the behavior-log resets).
      Seq("trend.csv", "trend.json", "trend.png").foreach(name =>
        try java.nio.file.Files.deleteIfExists(new java.io.File(dir, name).toPath) catch { case _: Exception => })

      return
    }

    try {
      dir.mkdirs()
      val utf8 = java.nio.charset.StandardCharsets.UTF_8
      // Render the PNG before any file lands: a render failure writes
      // nothing instead of leaving fresh CSV/JSON beside a stale PNG.
      // Temp+rename per file (review fix M23): a failure mid-write
      // leaves the previous game's file intact instead of a
      // truncated one under the final name.
      val png = trendPngBytes(supplySeries.toSeq, armySeries.toSeq)
      def writeAtomic(name: String, bytes: Array[Byte]): Unit = {
        val target = new java.io.File(dir, name)
        val tmp = new java.io.File(dir, name + ".tmp")
        java.nio.file.Files.write(tmp.toPath, bytes)
        try {
          java.nio.file.Files.move(tmp.toPath, target.toPath,
            java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch {
          case _: Exception => java.nio.file.Files.move(tmp.toPath, target.toPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
      }
      writeAtomic("trend.csv",
        trendCsv(sampledFrames.toSeq, supplySeries.toSeq, armySeries.toSeq, mineralSeries.toSeq).getBytes(utf8))
      writeAtomic("trend.json",
        trendJson(sampledFrames.toSeq, supplySeries.toSeq, armySeries.toSeq, mineralSeries.toSeq).getBytes(utf8))
      writeAtomic("trend.png", png)
    } catch {
      case exception: Exception =>
        Debugging.ErrorLedger.note(
          Debugging.ErrorLedger.exceptionKey(exception), Debugging.ErrorLedger.Priority.Medium, exception.toString)
    }
  }

  private[Debugging] def trendPngBytes(supply: Seq[Int], army: Seq[Int]): Array[Byte] = {
    val width = 1200
    val height = 480
    val left = 60
    val top = 36
    val plotW = width - left - 20
    val plotH = height - top - 44
    val image = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    try {
      g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
      g.setColor(java.awt.Color.WHITE)
      g.fillRect(0, 0, width, height)
      def safeMax(series: Seq[Int]): Int = if (series.isEmpty) 0 else series.max
      // One shared true-value scale (owner order 2026-12-28):
      // gridlines + labels every 100 units, so thresholds read
      // directly (100 even, 120 weak-PvP, 500 forced-fight).
      val axisMax = sharedAxisMax(safeMax(supply), safeMax(army))
      g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 12))
      yAxisTicks(axisMax).foreach(tick => {
        val y = top + plotH - (tick.toDouble / axisMax * plotH).toInt
        g.setColor(java.awt.Color.LIGHT_GRAY)
        g.drawLine(left, y, left + plotW, y)
        val label = tick.toString
        g.setColor(java.awt.Color.BLACK)
        // Fixed-width estimate instead of getFontMetrics: the
        // metrics call crashed the Wine JVM natively at game end
        // (2026-12-28: bot.log truncated after the sparkline, no
        // trend files, no trace, no MatchOver - a hard native
        // death no Java catch can see). 12pt sans ~8px/char fits
        // the 60px left margin (worst "1000" = 32px).
        g.drawString(label, left - label.length * 8 - 6, y + 4)
      })
      g.setColor(java.awt.Color.BLACK)
      val stampSeconds = sampledFrames.lastOption.getOrElse(0) / 24
      // X labels every 30 seconds (owner order 2026-12-26), step
      // widened by the kernel when the plot is too narrow for 30s.
      xAxisLabelSeconds(stampSeconds, plotW).foreach { seconds =>
        val label = f"${seconds / 60}:${seconds % 60}%02d"
        val x = if (stampSeconds <= 0) left else left + (plotW.toDouble * seconds / stampSeconds).toInt
        g.drawString(label, x - 14, top + plotH + 18)
      }
      def drawSeries(series: Seq[Int], color: java.awt.Color): Unit = {
        if (series.isEmpty) return
        val maxValue = axisMax
        g.setColor(color)
        g.setStroke(new java.awt.BasicStroke(2.0f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND))
        if (series.size == 1) {
          // One sample draws no segment: plot the point itself.
          val y = top + plotH - (series.head.toDouble / maxValue * plotH).toInt
          g.fillOval(left - 3, y - 3, 6, 6)
        }
        series.indices.foreach { i =>
          if (i > 0) {
            val x1 = left + (i - 1) * plotW / (series.size - 1)
            val x2 = left + i * plotW / (series.size - 1)
            val y1 = top + plotH - (series(i - 1).toDouble / maxValue * plotH).toInt
            val y2 = top + plotH - (series(i).toDouble / maxValue * plotH).toInt
            g.drawLine(x1, y1, x2, y2)
          }
        }
      }
      drawSeries(supply, new java.awt.Color(37, 99, 235))
      drawSeries(army, new java.awt.Color(220, 38, 38))
      g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 13))
      g.setColor(new java.awt.Color(37, 99, 235))
      g.drawString(s"supplyUsed200 (max ${safeMax(supply)})", left, 18)
      g.setColor(new java.awt.Color(220, 38, 38))
      g.drawString(s"armyStrengthUnits (max ${safeMax(army)})", left + 240, 18)
      g.setColor(java.awt.Color.BLACK)
      g.drawString("both series on one shared scale (y ticks every 100)", left, height - 8)
    } finally {
      g.dispose()
    }
    val bytes = new java.io.ByteArrayOutputStream()
    // No PNG encoder (returns false) must fail loudly into the
    // caller's catch instead of writing a zero-byte trend.png.
    if (!javax.imageio.ImageIO.write(image, "png", bytes))
      throw new IllegalStateException("no PNG ImageWriter available")

    bytes.toByteArray
  }

  def enabled: Boolean = With.configuration != null && With.configuration.cherryVis && ! With.umsMode

  def initialize(): Unit = {
    trace = new GameTrace
    lastOwner.clear()
    lastOwnerRef.clear()
    lastBehavior.clear()
    lastBehaviorRef.clear()
    lastBoard.clear()
    lastDecision.clear()
    knownUnits.clear()
    rearmedUnits.clear()
    pendingFirstSeenPixel.clear()
    pendingFirstSeenFrame.clear()
    lastStrategicMessage = ""
    lastExpansionsLogged = ""
    supplySeries.clear()
    armySeries.clear()
    mineralSeries.clear()
    sampledFrames.clear()
    Macro.Actions.ExpansionReasons.reset()
    Debugging.Probe.reset()
    Debugging.TempUnitLog.reset()
    Debugging.ShotLog.reset()
    Debugging.DetachedUnitAudit.reset()
    Micro.Actions.Scouting.UmsSearch.reset()
    Micro.Actions.Combat.Decisionmaking.PvZFightGate.resetMemo()
    Micro.Actions.Combat.Decisionmaking.RetreatExceptions.resetMemo()
    Micro.Actions.Combat.Decisionmaking.FightOrFlee.resetWorkerGuardMemo()
    Micro.Actions.Combat.Decisionmaking.Combat.resetWalkMemos()
    Micro.Actions.Combat.Decisionmaking.BaseHug.resetMemo()
    Micro.Actions.Basic.WorkerCombatSupport.resetMemo()
    Macro.Facts.MacroCounting.resetMemo()
    Macro.Actions.EmergencyCannonExtender.reset()
    Micro.Actions.Protoss.Detector.BeDetector.reset()
    Micro.Actions.Combat.Tactics.DuelCommit.reset()
    Micro.Actions.Protoss.BeScout.reset()
    Micro.Actions.Protoss.BeDarkTemplar.reset()
    Micro.Actions.Protoss.Corsair.BeCorsair.reset()
    Micro.Actions.Scouting.ScoutPressureDepot.reset()
    Micro.Actions.Protoss.BeArbiter.reset()
    Debugging.ErrorLedger.reset()
    Debugging.DeathWatch.reset()
    Debugging.BehaviorLog.reset()
    Debugging.UnitBehaviorLog.reset()
    Utilities.Latches.resetAll()
    Debugging.FormationPathAudit.reset()
    lastStrategy = ""
  }

  def update(): Unit = {
    if ( ! enabled) return
    noteFirstSeen(With.units.ours)
    noteFirstSeen(With.units.neutral)
    val strategy = With.strategy.strategiesSelected.toSeq.map(_.toString).sorted.mkString("+")
    if (strategy != lastStrategy) {
      lastStrategy = strategy
      trace.logState(With.frame, "Strategy", strategy)
      logStrategic("Strategy: " + strategy)
    }
    // Global strength (ported from f/step-a; display only): ArmyStrength
    // is the all-units skim ratio, ArmyStrengthUnits the mobile-only
    // skim ratio (see Information.Battles.Army).
    board("ArmyStrength", Information.Battles.Army.strength.toInt.toString)
    board("ArmyStrengthUnits", Information.Battles.Army.strengthUnits.toInt.toString)
    board("SupplyUsed200", With.self.supplyUsed200.toString)
    // Sampled trend series (owner order 2026-12-24): fixed 24-frame
    // cadence into game_values plus the in-memory series behind the
    // end-of-game sparklines - the collapse moment reads off the
    // cliffs (army + supply falling together = lost battle).
    // Paused frames repeat onFrame at the same frame number: sample
    // each frame at most once or a pause duplicates rows unboundedly.
    if (samplingDue(With.frame, sampledFrames.lastOption)) {
      val supply = With.self.supplyUsed200
      val armyUnits = Information.Battles.Army.strengthUnits.toInt
      trace.sampleValue(With.frame, "SupplyUsed200", supply)
      trace.sampleValue(With.frame, "ArmyStrengthUnits", armyUnits)
      trace.sampleValue(With.frame, "Minerals", With.self.minerals)
      supplySeries += supply
      armySeries += armyUnits
      mineralSeries += With.self.minerals
      sampledFrames += With.frame
    }
    board("MiddleChoke", Information.Geography.Chokes.middleChoke.map(edge =>
      edge.pixelCenter.x + "," + edge.pixelCenter.y).getOrElse("none"))
    // Expansion ledger (ported from f/step-a): why each next base was
    // allowed, e.g. "2(Natural expansion), 3(Expansion)" - change-only.
    // Most allowances here carry no reason yet and render the fallback
    // label (visible debt, by design - see .ai/cherryvis-port.md).
    val expansionsRendered = Macro.Actions.ExpansionReasons.render(
      Macro.Facts.MacroFacts.unitsComplete(With.self.townHallClass))
    board("Expansions", expansionsRendered)
    if (expansionsRendered != lastExpansionsLogged) {
      lastExpansionsLogged = expansionsRendered
      logStrategic("Expansions: " + expansionsRendered)
    }
  }

  /**
   * Who drives the unit (the tactic/client that claimed it via intend()).
   * Change-only: steady ownership costs one map lookup, never a row
   * (same client object short-circuits before any string is built).
   */
  def noteOwner(unitId: Int, owner: Any): Unit = {
    // Manager changes ride the probe too: UMS games emit no trace, so
    // the active intent-client would otherwise be invisible there.
    // Change-only like the trace channel below (the probe dedups).
    Debugging.Probe.note("Owner", unitId, shortName(owner))
    if ( ! enabled) return

    val ref = owner.asInstanceOf[AnyRef]
    if (lastOwnerRef.getOrElse(unitId, null) eq ref) return
    lastOwnerRef(unitId) = ref
    val name = shortName(owner)
    if (lastOwner.getOrElse(unitId, "") != name) {
      lastOwner(unitId) = name
      trace.logManager(With.frame, unitId, name)
      // The viewer Task tab reads this: one id per managing class, shared
      // by its whole crew, so the tab lists managers instead of reasons.
      // Reasons ride the unit log (decision) instead - the tab answers
      // "who controls the unit", the log answers "why this behavior".
      trace.logTask(With.frame, unitId, name, name)
    }
  }

  /**
   * What the unit is doing (the top-level intent action).
   * Change-only like the owner above.
   */
  def noteBehavior(unitId: Int, behavior: Any): Unit = {
    // Only order-issuing behaviors are logged (owner order): container
    // actions (Idle chain, mission wrappers) hold no orders of their
    // own and never appear as unit behavior here.
    if ( ! behavior.isInstanceOf[Micro.Agency.UnitBehavior]) return

    // Marker behaviors also ride the probe (UMS emits no trace); plain
    // intent actions (the Idle chain) are not probed here - they appear
    // only as decision chains in traced games.
    Debugging.Probe.note("Action", unitId, shortName(behavior))
    if ( ! enabled) return

    val ref = behavior.asInstanceOf[AnyRef]
    if (lastBehaviorRef.getOrElse(unitId, null) eq ref) return
    lastBehaviorRef(unitId) = ref
    val name = shortName(behavior)
    if (lastBehavior.getOrElse(unitId, "") != name) {
      lastBehavior(unitId) = name
      trace.logTooltip(With.frame, unitId, name)
    }
  }

  def board(key: String, value: String): Boolean = {
    if ( ! enabled) return false
    if (lastBoard.getOrElse(key, "") != value) {
      lastBoard(key) = value
      trace.logState(With.frame, key, value)
      true
    } else false
  }

  private var lastStrategicMessage: String = ""
  private var lastExpansionsLogged: String = ""

  /**
   * Strategic-decision line for the viewer Logs tab (owner order
   * 2026-12-22): single global lines for decisions worth reading
   * back - strategy selection, attack posture, expansion ledger -
   * change-only like every other channel, so steady state is free.
   */
  def logStrategic(message: String): Unit = {
    if ( ! enabled) return
    if (lastStrategicMessage != message) {
      lastStrategicMessage = message
      trace.logGlobal(With.frame, message, "Strategic")
    }
  }

  /**
   * Why the unit is doing what it is doing (Stardust `CherryVis::log(id)`).
   * Change-only like owner/behavior above: a steady reason costs one map
   * lookup, never a row, so per-frame call sites stay free in traced games.
   */
  def decision(unitId: Int, reason: String): Unit = {
    if ( ! enabled) return

    if (lastDecision.getOrElse(unitId, "") != reason) {
      lastDecision(unitId) = reason
      trace.logUnitLine(With.frame, unitId, reason)
    }
  }

  def log(message: String): Unit = {
    if ( ! enabled) return
    trace.logGlobal(With.frame, message, "Unknown")
  }

  def managerRows(unitId: Int): Map[Int, String] = {
    import scala.collection.JavaConverters._
    trace.managerRows(unitId).asScala.map(pair => (pair._1.intValue, pair._2)).toMap
  }

  def finish(isWinner: Boolean): Unit = {
    if ( ! enabled) return
    try {
      val summary = new GameSummary
      summary.gameDurationFrames  = With.frame
      summary.map                 = With.mapFileName
      summary.playerName          = With.self.name
      summary.playerRace          = With.self.raceCurrent.toString
      summary.playerWin           = isWinner
      summary.enemyName           = With.enemy.name
      summary.enemyRace           = With.enemy.raceCurrent.toString
      summary.enemyWin            = ! isWinner

      new java.io.File(With.bwapiData.write + "/" + directoryName).mkdirs()
      val prefix = directoryName + "/"
      // Streamed render (2026-12-23): long macro games carry millions of
      // decision lines; building one giant string for trace.json and
      // printing it twice exceeded the onEnd watchdog under Wine and the
      // trace was lost. trace_raw.json is a byte copy of trace.json.
      val traceFile = java.nio.file.Paths.get(With.bwapiData.write, prefix + "trace.json")
      // Stream to temp, rename onto the final name only when the
      // render completed (review fix M23): a watchdog kill mid-render
      // leaves no truncated trace.json masquerading as complete, and
      // trace_raw.json copies only from a completed trace.
      val traceTmp = java.nio.file.Paths.get(With.bwapiData.write, prefix + "trace.json.tmp")
      val writer = java.nio.file.Files.newBufferedWriter(traceTmp, java.nio.charset.StandardCharsets.UTF_8)
      try { trace.writeTraceJson(writer, true) } finally { writer.close() }
      try {
        java.nio.file.Files.move(traceTmp, traceFile,
          java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
      } catch {
        case _: Exception => java.nio.file.Files.move(traceTmp, traceFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
      }
      java.nio.file.Files.copy(traceFile, java.nio.file.Paths.get(With.bwapiData.write, prefix + "trace_raw.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
      With.bwapiData.writeToFile(prefix + "game_summary.json", summary.toJson)
    } catch {
      case exception: Exception => With.logger.onException(exception)
      // Render failures (OOM on giant traces) must not escape onEnd.
      case error: Throwable =>
        Debugging.ErrorLedger.note(
          "exception." + error.getClass.getSimpleName + ".at.unknown",
          Debugging.ErrorLedger.Priority.High,
          error.toString)
        System.err.println("[cherryvis] finish failed: " + error)
        error.printStackTrace()
    }
  }

  /**
   * First-seen records feed the viewer match (same type within 25px at
   * the recorded frame, no retry). A mobile unit at completion still
   * reports its producer position - a crowd the viewer matches nothing
   * in, so every late unit reads "i???" while frame-0 seeds match.
   * Statics record at once (position never changes); mobiles defer
   * seven frames past completion until walked out with a position of
   * their own. Dead or gone by then drop silently. Capability is read
   * off the class, never the state: canMove needs aliveAndComplete,
   * so a training unit would take the immediate branch at its
   * producer. (Ported from f/step-a with the CherryVis parity pass.)
   */
  private def deferFirstSeen(unit: UnitInfo): Unit = {
    trace.firstSeen.defer(unit.id, With.frame)
    if ( ! pendingFirstSeenPixel.contains(unit.id)) {
      pendingFirstSeenPixel(unit.id) = unit.pixel
      pendingFirstSeenFrame(unit.id) = With.frame
    }
  }

  private def noteFirstSeen(units: Iterable[UnitInfo]): Unit = {
    units.foreach(unit => {
      // Buildings never record (owner order 2026-12-22): the viewer
      // needs no first-seen anchor for statics, and mineral/building
      // rows only crowded the match.
      if (CherryVis.shouldRecordFirstSeen(unit.unitClass.isBuilding)) {
        if (knownUnits.add(unit.id)) {
          if ( ! unit.unitClass.canMove) recordFirstSeen(unit)
          else deferFirstSeen(unit)
        } else if (unit.complete && unit.unitClass.canMove && rearmedUnits.add(unit.id)) {
          // Completion re-arms the deferral: a unit training past the first
          // window would otherwise drop out of pending and never record.
          // The reference pixel resets to the completion position.
          pendingFirstSeenPixel.remove(unit.id)
          pendingFirstSeenFrame.remove(unit.id)
          deferFirstSeen(unit)
        }
      }
    })
    import scala.collection.JavaConverters._
    trace.firstSeen.pollDue(With.frame).asScala.foreach(id => {
      With.units.getId(id).filter(u => u.alive && u.complete).foreach { unit =>
        val refPixel = pendingFirstSeenPixel.getOrElse(id, unit.pixel)
        val since = pendingFirstSeenFrame.getOrElse(id, With.frame)
        if (CherryVis.shouldRedefer(unit.pixelDistanceSquared(refPixel), With.frame - since)) {
          // Still inside the producer's crowd (the BetaStar worker
          // case: 46 probes recorded at the exact Nexus pixel, each
          // reading "i???" in the viewer): wait for a walked-out
          // position of its own instead of recording the crowd point.
          trace.firstSeen.defer(id, With.frame)
        } else {
          recordFirstSeen(unit)
          pendingFirstSeenPixel.remove(id)
          pendingFirstSeenFrame.remove(id)
        }
      }
      if ( ! With.units.getId(id).exists(_.alive)) {
        pendingFirstSeenPixel.remove(id)
        pendingFirstSeenFrame.remove(id)
      }
    })
  }

  private def recordFirstSeen(unit: UnitInfo): Unit = {
    trace.firstSeen.record(With.frame, unit.id, unit.unitClass.id, unit.pixel.x, unit.pixel.y)
    trace.firstSeen.noteEngineId(unit.id, unit.id)
  }

  /** First-seen recording gate (pure kernel for the suite):
    * buildings never record (owner order 2026-12-22). */
  def shouldRecordFirstSeen(isBuilding: Boolean): Boolean = ! isBuilding

  /** Walk-out radius for a deferred first-seen record: the viewer
    * matches same-type units within 25px at the recorded frame
    * (FirstSeen policy), so a record only counts once the unit has
    * walked its own 25px away from the deferral point. */
  val firstSeenWalkoutPx: Int = 25

  /** Hard cap on re-deferrals (frames): a hull that never walks out
    * records anyway after this long instead of vanishing. */
  val firstSeenMaxDeferFrames: Int = 240

  /** Pure re-deferral predicate (suite-pinned): still inside the
    * walk-out radius and under the deferral cap. */
  def shouldRedefer(distanceSquaredFromDeferPx: Double, framesSinceDefer: Int): Boolean =
    distanceSquaredFromDeferPx < firstSeenWalkoutPx.toDouble * firstSeenWalkoutPx && framesSinceDefer < firstSeenMaxDeferFrames

  private def shortName(value: Any): String = {
    if (value == null) return ""
    value.getClass.getSimpleName.stripSuffix("$")
  }
}
