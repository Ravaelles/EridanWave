package Debugging

import Lifecycle.With
import Performance.TaskQueue.{TaskQueueParallel, TaskQueueSerial}
import Performance.Tasks.TimedTask

import scala.collection.mutable

/** TEMP perf sonda (revert after the ZDLH slowdown is attributed):
 * coarse per-stage frame timers plus an end-of-game task-tree dump.
 * Logs only slow frames, so quiet games stay quiet. */
object TempPerfSonda {

  private val frameMs = mutable.LinkedHashMap[String, Long]()
  private var frameTotal: Long = 0L

  def time[T](label: String)(body: => T): T = {
    val t0 = System.nanoTime()
    try body
    finally {
      val ms = (System.nanoTime() - t0) / 1000000
      frameMs(label) = frameMs.getOrElse(label, 0L) + ms
      frameTotal += ms
    }
  }

  def endFrame(): Unit = {
    if (frameTotal >= 40) {
      val parts = frameMs.toSeq.sortBy(-_._2).map { case (k, v) => s"$k=$v" }.mkString(" ")
      With.logger.debug(s"PERF-SLOW f${With.frame} total=$frameTotal $parts")
    }
    frameMs.clear()
    frameTotal = 0L
  }

  private val stageTotals = mutable.LinkedHashMap[String, Long]()
  private val stageCounts = mutable.LinkedHashMap[String, Long]()

  def stage[T](name: String)(body: => T): T = {
    val t0 = System.nanoTime()
    try body
    finally {
      val ms = (System.nanoTime() - t0) / 1000000
      stageTotals(name) = stageTotals.getOrElse(name, 0L) + ms
      stageCounts(name) = stageCounts.getOrElse(name, 0L) + 1L
    }
  }

  def dumpTasks(): Unit = {
    stageTotals.toSeq.sortBy(-_._2).take(20).foreach { case (name, ms) =>
      val n = stageCounts.getOrElse(name, 0L)
      val mean = if (n == 0) 0.0 else ms.toDouble / n
      With.logger.debug(f"PERF-STAGE $name runs=$n totalMs=$ms meanMs=$mean%.3f")
    }
    def rec(t: TimedTask, depth: Int): Unit = {
      val pad = "  " * depth
      With.logger.debug(s"PERF-TASK $pad${t.name} runs=${t.runsTotal} totalMs=${t.runMsTotal} maxMs=${t.runMsMax}")
      t match {
        case q: TaskQueueParallel => q.tasks.foreach(rec(_, depth + 1))
        case q: TaskQueueSerial   => q.tasks.foreach(rec(_, depth + 1))
        case _                    =>
      }
    }

    With.logger.debug(s"PERF-TASK end of game at frame ${With.frame}")
    rec(With.tasks, 0)
    With.agents.actionPerformance.toSeq.sortBy(-_._2.durationNanos).take(20).foreach { case (name, p) =>
      With.logger.debug(f"PERF-ACT $name invocations=${p.invocations} totalMs=${p.totalMs}%.1f meanMs=${p.meanMs}%.3f")
    }
  }
}
