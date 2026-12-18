package Macro.Scheduling.Simulation

import Debugging.CherryVis.CherryVis
import Debugging.ErrorLedger
import ProxyBwapi.UnitClasses.UnitClass

import scala.collection.mutable

/**
 * Build latency stamps (owner order, Steamhammer zero-build +
 * BetaStar cannon strand): one greppable line per link of the
 * want-to-warp chain - the sim first refuses a building
 * (BUILDWANT episode per class), a producer commissions at
 * its creation frame (consuming the episode latch), a
 * foundation sticks, a builder dispatches, the warp starts
 * (BUILDLATENCY with elapsed seconds per segment). Buildings
 * the sim never lets through die as BUILDWANT episodes beside
 * the denied histograms; buildings that warp stamp their full
 * split so the next stall names its segment instead of the
 * whole chain. Lines ride the CherryVis log channel
 * (uncapped) and the error ledger (aggregated per class).
 */
object BuildLatency {

  private val simWant = mutable.HashMap.empty[UnitClass, Int]
  private var lastFrame: Int = -1

  private def guard(frame: Int): Unit = {
    // Frames restart per game: a backwards frame clears stale
    // episode latches from the previous game in this JVM.
    if (frame < lastFrame) simWant.clear()
    lastFrame = frame
  }

  /** Seconds between two frames (24 fps, the game's own rate). */
  def seconds(fromFrame: Int, toFrame: Int): Double =
    math.max(0, toFrame - fromFrame) / 24.0

  /** First sim denial of this class this episode (MacroSim
    * calls per denied frame; only the first latches). */
  def noteDenied(buildingClass: UnitClass, frame: Int): Unit = {
    guard(frame)
    if ( ! simWant.contains(buildingClass)) {
      simWant(buildingClass) = frame
      val line = f"BUILDWANT $buildingClass denied-in-sim at $frame"
      CherryVis.log(line)
      ErrorLedger.note(
        "BuildWant.at." + buildingClass.toString,
        ErrorLedger.Priority.Low,
        line)
    }
  }

  /** Starvation threshold, in frames (owner order): thirty
    * seconds of continuous sim denial for one class counts as
    * starved - seeded projections below early building costs
    * otherwise deny insertion forever (Steamhammer zero-build:
    * zero producers for a whole game at banked 600). */
  val starvedThresholdFrames: Int = 720

  /** Denied-since frame for this class's standing episode. */
  def deniedSince(buildingClass: UnitClass, frame: Int): Option[Int] = {
    guard(frame)
    simWant.get(buildingClass)
  }

  /** Starved (pure frame arithmetic for the suite): the sim
    * has refused this class for at least the threshold. */
  def starved(buildingClass: UnitClass, frame: Int): Boolean =
    deniedSince(buildingClass, frame).exists(since => frame - since >= starvedThresholdFrames)

  /** Forced-insert stamp: the starved building entered the
    * queue at the tail anyway, blocker named for the log.
    * The episode clock restarts at the force (review fix):
    * a producer created-then-cancelled must not re-arm the
    * force every frame, only after another full window. */
  def noteForced(buildingClass: UnitClass, frame: Int, blocker: String): Unit = {
    guard(frame)
    simWant(buildingClass) = frame
    val line = f"BUILDFORCED $buildingClass starved insert at $frame blocker=$blocker"
    CherryVis.log(line)
    ErrorLedger.note(
      "BuildForced.at." + buildingClass.toString,
      ErrorLedger.Priority.Low,
      line)
  }

  /** Producer commissioning: the want frame IS the producer's
    * creation frame (the sim-denial latch only marks episodes -
    * the seeded template queue denies every class at frame 0,
    * which would poison early latencies with queue archaeology).
    * The episode latch SURVIVES commissioning (review fix): a
    * producer created-then-cancelled must not reset the starved
    * clock - only the warp itself (noteCommissioned) ends the
    * episode, so tech churn cannot starve forever in cycles. */
  def commissioned(buildingClass: UnitClass, producerFrame: Int): Int = {
    guard(producerFrame)
    producerFrame
  }

  /** Warp-start stamp: total want-to-warp seconds with the
    * foundation and dispatch splits named (missing frames read
    * as the warp frame - the trainee arrived unannounced). */
  def noteCommissioned(buildingClass: UnitClass, wantFrame: Int, foundationFrame: Int, dispatchedFrame: Int, warpFrame: Int, urgent: Boolean): Unit = {
    guard(warpFrame)
    simWant.remove(buildingClass)
    val foundation = if (foundationFrame < 0) warpFrame else foundationFrame
    val dispatched = if (dispatchedFrame < 0) warpFrame else dispatchedFrame
    val line = f"BUILDLATENCY $buildingClass want@$wantFrame foundation@$foundation dispatched@$dispatched warp@$warpFrame total=${seconds(wantFrame, warpFrame)}%.1fs toFoundation=${seconds(wantFrame, foundation)}%.1fs toDispatch=${seconds(foundation, dispatched)}%.1fs toWarp=${seconds(dispatched, warpFrame)}%.1fs urgent=$urgent"
    CherryVis.log(line)
    ErrorLedger.note(
      "BuildLatency.at." + buildingClass.toString,
      ErrorLedger.Priority.Low,
      line)
  }
}
