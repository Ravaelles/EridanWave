package Lifecycle

import Debugging._
import Utilities.?
import bwapi.{DefaultBWListener, Player}

class EridanWave extends DefaultBWListener {

  // Wall-clock match start (GameSummary "Real seconds", owner order
  // 2026-12-22); reset per game in onStart.
  private var startMillis: Long = 0L

  private def timeFrameZero(todo: () => Unit): Unit = {
    val msBefore = System.nanoTime / 1000000
    todo()
    if (With.frame == 0) {
      With.frame0ms += System.nanoTime / 1000000 - msBefore
    }
  }

  override def onStart(): Unit = {
    startMillis = System.currentTimeMillis()
    With.frame0ms = 0
    timeFrameZero(() => {
      tryCatch(() => {
        With.onStart()
        With.logger.debug(f"[keyboard] ${Lifecycle.Keyboard.Keyboard.status()}")
        Debugging.CherryVis.CherryVis.initialize()
        With.history.onStart()
        Debugging.HitsTaken.reset()
        Debugging.VolleyWaste.reset()
        With.units.onStart()
        UmsMode.detectAndApply()
        With.grids.creep.update()
        With.geography.onStart()
        unpauseIfPaused()
      })})
  }

  override def onFrame(): Unit = {
    timeFrameZero(() => {
      tryCatch(() => {
        With.performance.startFrame()
        With.onFrame()
        unpauseIfPaused()
        With.latency.onFrame()
        With.units.onFrame()
        Debugging.DeathWatch.update()
        Lifecycle.HitCounter.onFrame(With.units.ours)
        // Parked while paused: the engine is frozen by togglePause, but
        // onFrame keeps arriving, so tracking, chat commands, camera and
        // visualization keep running and the overlay never vanishes.
        // Decisions, orders and speed tweaks stay parked until resume.
        if ( ! Keyboard.GameCommands.isBotPaused) MapSpecificCommander.onFrame()
        if ( ! Keyboard.GameCommands.isBotPaused) UmsMode.onFrame()
        With.gathering.updateAccelerantPixels()
        With.lambdas.onFrame()
        if ( ! Keyboard.GameCommands.isBotPaused) With.tasks.run(With.performance.msBeforeTarget)
        With.efficiency.update()
        With.storyteller.onFrame()
        Debugging.CherryVis.CherryVis.update()
        // Ladder map diagnostics; meaningless (and baseless-crashy) on UMS maps.
        if ( ! With.umsMode) WriteMapCSV()
        With.performance.endFrame()
        With.camera.onRun(24000)
        With.visualization.onRun(24000)
      })
      // If we don't initialize static units on frame 0 we're in trouble
      tryCatch(() => if (With.frame == 0 && With.units.neutral.isEmpty) { With.units.onFrame() })
    })
  }

  override def onUnitDestroy(unit: bwapi.Unit): Unit = {
    tryCatch(() => With.units.onUnitDestroy(unit))
  }

  override def onUnitComplete(unit: bwapi.Unit): Unit = {}
  override def onUnitDiscover(unit: bwapi.Unit): Unit = {}
  override def onUnitHide(unit: bwapi.Unit): Unit = {}

  override def onUnitMorph(unit: bwapi.Unit): Unit = {}

  override def onUnitRenegade(unit: bwapi.Unit): Unit = {
    tryCatch(() => With.units.onUnitRenegade(unit))
  }

  private var enginePauseNoticed = false

  /**
   * Atlantis parity, generalized: a paused engine with no onFrame flow looks
   * exactly like a dead bot, and Wine can pause the game on focus loss at any
   * time. Lift any pause we did not order ourselves; never fight our own
   * toggle (botPaused tracks exactly the pauses we issued).
   * Edge-triggered: one resume per fresh pause, so a game that insists on
   * staying paused is not spammed every frame.
   */
  private def unpauseIfPaused(): Unit = {
    try {
      val foreignPause = With.game != null && With.game.isPaused && ! Keyboard.GameCommands.isBotPaused
      if (foreignPause && ! enginePauseNoticed) {
        With.game.resumeGame()
        With.logger.debug("Game was paused by something else - sent ResumeGame")
      }
      enginePauseNoticed = foreignPause
    } catch { case exception: Exception => With.logger.quietlyOnException(exception) }
  }

  override def onEnd(isWinner: Boolean): Unit = {
    // Watchdog backstop: any hang in the summary/trace/flush writes
    // below still ends this Wine session (supervisor waits for JVM death).
    // 120s (was 45s): the trace render legitimately scales with game
    // length - in long scbw games it overran 45s and the watchdog killed
    // the JVM mid-render, losing trace and log alike (2026-12-23). The
    // flush below now precedes the render, so even a watchdog kill keeps
    // the normal log and errors.json; this budget is for the trace alone.
    val shouldExit = try { Lifecycle.Launch.GameLauncherFactory.isWineSession() && With.frame > 120 } catch { case _: Throwable => false }
    if (shouldExit) {
      val watchdog = new Thread(() => {
        try { Thread.sleep(120000); System.exit(0) } catch { case _: Throwable => }
      })
      watchdog.setDaemon(true)
      watchdog.start()
    }
    var bodyCompleted = false
    tryCatch(() => {
      With.logger.debug(f"Game ended in ${?(isWinner, "victory", "defeat")}")
      // Per-step guards (review fix M22): one subsystem's onEnd
      // failure must not eat the score box, trend files, trace or
      // ledger finishes below - the diagnostics tail is stepwise.
      tryCatch(() => With.history.onEnd(isWinner))
      tryCatch(() => With.gathering.onEnd())
      tryCatch(() => With.storyteller.onEnd())
      tryCatch(() => With.simulation.onEnd())
      tryCatch(() => With.gg.onEnd(isWinner))
      // Atlantis GameSummary parity (ported from f/step-a): the run ends
      // with a score box on stdout (the client log tees it), so log
      // readers (ums-smoke) see the result without the debug log.
      // Score computations guarded per step (review fix M22): a
      // throw computing the box/details must not skip the tail.
      tryCatch(() => System.out.println(GameSummary.box(
        isWinner,
        Information.Battles.KillLedger.killed,
        Information.Battles.KillLedger.lost,
        umsMapName = if (With.umsMode && With.mapFileName != null) Some(GameSummary.umsMapBannerName(With.mapFileName)) else None)))
      val producedByClass = try {
        Information.Battles.KillLedger.renderByClass(
          ProxyBwapi.UnitClasses.UnitClasses.all.flatMap(unitClass => {
            val n = Macro.Facts.MacroFacts.unitsEverComplete(unitClass)
            if (n > 0) Some(Information.Battles.KillLedger.shortClassName(unitClass) -> n) else None
          }).toMap)
      } catch { case exception: Exception => With.logger.onException(exception); "" }
      tryCatch(() => System.out.println(GameSummary.details(
        With.frame,
        Information.Battles.KillLedger.killed,
        Information.Battles.KillLedger.lost,
        Information.Battles.KillLedger.killedResources,
        Information.Battles.KillLedger.lostResources,
        HitCounter.total,
        producedByClass,
        Information.Battles.KillLedger.renderByClass(Information.Battles.KillLedger.killedByClass),
        Information.Battles.KillLedger.renderByClass(Information.Battles.KillLedger.lostByClass),
        realSeconds = if (startMillis > 0) (System.currentTimeMillis() - startMillis) / 1000 else 0L)))
      // Per-class resource balance (KillCredits ledger): production
      // debt vs kill bounties, average per produced hull. Each display
      // block carries its own guard (review fix): a throw here must
      // never skip the flush/finish tail below.
      tryCatch(() => Tactic.Missions.evaluation.KillCredits.summaryLines.foreach(line => {
        System.out.println(line)
        With.logger.debug(line)
      }))
      // Army/supply trend sparklines (sampled every 24 frames): the
      // collapse moment reads off the cliffs in a plain log.
      tryCatch(() => Debugging.CherryVis.CherryVis.trendLines.foreach(line => {
        System.out.println(line)
        With.logger.debug(line)
      }))
      tryCatch(() => Debugging.CherryVis.CherryVis.writeTrendFiles(With.bwapiData.write))
      // Cross-bot ledgers on stdout beside the score box (old branch
      // EndOfGame parity): wasted volleys and hits taken, once per game.
      tryCatch(() => System.out.println(Debugging.VolleyWaste.summary()))
//      System.out.println(Debugging.HitsTaken.summary())
      tryCatch(() => {
        val now = java.time.LocalTime.now()
        System.out.println(GameSummary.matchOver(
          isWinner,
          ?(With.enemies.nonEmpty, With.enemies.map(_.name).mkString("+"), With.history.currentEnemyName),
          now.getHour,
          now.getMinute))
      })
      // Flush BEFORE the trace render (2026-12-23): the render scales
      // with game length, and a watchdog kill mid-render must not take
      // the normal log (and errors.json) down with the trace. Flush is
      // idempotent (buffers are not cleared), so the post-render flush
      // below only adds lines logged during the render itself.
      // errors.json finishes BEFORE the render too (review fix M21):
      // the comment promised both files survive a mid-render kill -
      // finishing the ledger only after the render lost errors.json
      // to exactly that kill. Post-render finishes below still land
      // render-failure notes (bounded fixpoint, unchanged snapshots
      // skip the rewrite).
      With.logger.flush()
      tryCatch(() => Debugging.ErrorLedger.finish())
      With.logger.flush()
      tryCatch(() => Debugging.CherryVis.CherryVis.finish(isWinner))
      tryCatch(() => Debugging.ErrorLedger.finish())
      With.logger.flush()
      tryCatch(() => Debugging.ErrorLedger.finish())
      With.logger.flush()
      // Behavior writers flush every 24 frames into an 8KiB buffer:
      // close them now or the tail rows (the death-relevant chain
      // changes) die with the process at the System.exit below.
      try { Debugging.BehaviorLog.close() } catch { case _: Throwable => }
      try { Debugging.UnitBehaviorLog.close() } catch { case _: Throwable => }
      // Terminate the combat visualizer if we launched it at start
      try { if (With.configuration != null && With.configuration.debugging && With.configuration.simviz) Debugging.CombatVisIO.terminateVisualizer() } catch { case exception: Exception => With.logger.quietlyOnException(exception) }
      bodyCompleted = true
    })
    // Flush only when the body threw mid-way: non-Wine sessions have
    // no second flush, and With.onStart replaces the Logger next game.
    if ( ! bodyCompleted) try {
      With.logger.flush()
      Debugging.BehaviorLog.close()
      Debugging.UnitBehaviorLog.close()
    } catch { case _: Throwable => }
    // Single-session Wine runs: the end of the match is the end of the
    // process tree (Atlantis parity). The supervisor waits for this JVM to
    // die and then tears the session down; without it the script sits in
    // `while kill -0 CLIENT_PID` until Escape. Ladder/tournaments keep
    // running: the next match reuses this process.
    // Guarded by frame count: an onEnd delivered without a game ever running
    // (stale score screen on attach) must not kill a fresh session.
    if (shouldExit) {
      try {
        System.out.println(f"Exiting after game end at frame ${With.frame}")
        With.logger.debug(f"Exiting after game end at frame ${With.frame}")
        With.logger.flush()
      } catch { case _: Throwable => }
      System.exit(0)
    }
  }
  
  override def onSendText(text: String): Unit = {
    tryCatch(() => KeyboardCommands.onSendText(text))
  }

  override def onReceiveText(player: Player, text: String): Unit = {
    tryCatch(() => KeyboardCommands.onReceiveText(text))
  }

  private def tryCatch(lambda: () => Unit): Unit = {
    try {
      lambda()
    } catch { case exception: Exception =>
      System.err.println("[launcher] Exception on frame " + With.frame + ": " + exception)
      exception.printStackTrace()
      With.logger.onException(exception)
    }
  }
}
