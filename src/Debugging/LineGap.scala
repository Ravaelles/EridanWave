package Debugging

import Lifecycle.PerGame
import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import scala.collection.mutable

/**
 * Line-gap ledger (owner order, 4+3Zeal): how far each warrior stands
 * from its nearest enemy, sampled every frame. Every twenty frames the
 * readout lands in the debug log (LINEGAP rows: foe gap, mate gap,
 * cooldown, last act), so a traceless UMS game still shows whether the
 * line forms as one or stands as two. Over the first three seconds
 * (the forming window) it folds every frame into the forming metric:
 * mean foe gap, summed deviation per frame, and the worst single
 * deviation from the pack mean - the number the dress must minimize.
 * Zero behavior, UMS-only readout, one summary line at game end.
 */
object LineGap extends PerGame {

  /** First-3s window, in frames: the forming window the line must own. */
  val formingWindowFrames: Int = 72

  /** Display cadence, in frames: one readout per unit this often. */
  val displayCadenceFrames: Int = 20

  private var curFrame: Int = -1
  private val curGaps = new mutable.ArrayBuffer[(Int, Double)]()
  private var windowFrames: Int = 0
  private var windowMeanSum: Double = 0.0
  private var windowDevSum: Double = 0.0
  private var worstDev: Double = 0.0
  private var worstFrame: Int = -1
  private var worstUnit: Int = -1
  private val unitGapSum = new mutable.HashMap[Int, Double]()
  private val unitGapN = new mutable.HashMap[Int, Int]()

  /** Walk-toward band, in tiles (owner order, 1DragWounded): a hull
   * moving toward a live foe inside this while a kite wants the frame
   * eats its hard-won gap - the march (or the tail) overwriting the
   * kite instead of shooting or yielding. */
  val walkTowardFoeTiles: Double = 3.9

  private val walkTowardNote = new mutable.HashMap[(Int, String), String]()

  override def reset(): Unit = {
    curFrame = -1
    curGaps.clear()
    windowFrames = 0
    windowMeanSum = 0.0
    windowDevSum = 0.0
    worstDev = 0.0
    worstFrame = -1
    worstUnit = -1
    firstShotFrame = -1
    unitGapSum.clear()
    unitGapN.clear()
    walkTowardNote.clear()
  }

  /**
   * Gap stats (pure tiles for the suite): mean foe gap, summed
   * deviation from the mean, and the worst single deviation - the
   * forming metric the dress minimizes.
   */
  def stats(gaps: Seq[Double]): (Double, Double, Double) = {
    if (gaps.isEmpty) return (0.0, 0.0, 0.0)

    val mean = gaps.sum / gaps.size
    val devs = gaps.map(g => math.abs(g - mean))

    (mean, devs.sum, devs.max)
  }

  /**
   * First-shot stats (pure tiles for the suite): mean foe gap and its
   * population standard deviation at the first ordered volley - the
   * number the rank must minimize. Zero behavior, UMS-only readout.
   */
  def firstShotStats(gaps: Seq[Double]): (Double, Double) = {
    if (gaps.isEmpty) return (0.0, 0.0)

    val mean = gaps.sum / gaps.size
    val variance = gaps.map(g => (g - mean) * (g - mean)).sum / gaps.size

    (mean, math.sqrt(variance))
  }

  private var firstShotFrame: Int = -1

  /**
   * First ordered volley (UMS-only readout, zero behavior): the frame
   * our first AttackUnit order issues, the ledger reads every live
   * warrior's center-tiles gap to its nearest live enemy and logs mean
   * with standard deviation - a thin firing rank reads small on both,
   * a clump reads far with a wide spread. Once per game.
   */
  def noteFirstShot(): Unit = {
    if ( ! With.umsMode || firstShotFrame >= 0) return

    firstShotFrame = With.frame
    val gaps = With.units.ours.view.filter(o => o.alive && o.unitClass.isWarrior).flatMap(o =>
      Maff.minBy(With.units.enemy.view.filter(_.alive))(o.pixelDistanceCenter(_))
        .map(foe => o.pixelDistanceCenter(foe) * Maff.inv32)).toSeq
    if (gaps.isEmpty) return

    val (mean, stddev) = firstShotStats(gaps)
    With.logger.debug(f"FIRSTSHOT f$firstShotFrame mean=$mean%.1f stddev=$stddev%.1f n=${gaps.size}")
  }

  def bump(unit: FriendlyUnitInfo): Unit = {
    if ( ! unit.unitClass.isWarrior) return

    val frame = With.frame
    if (frame != curFrame) {
      finalizeFrame()
      curFrame = frame
    }
    val gap = Maff.minBy(unit.matchups.threats.view.filter(_.likelyStillThere))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    if (gap < Double.PositiveInfinity) curGaps += ((unit.id, gap))
    // Walk-toward-foe watch (owner order, 1DragWounded): a hull moving
    // toward a live foe inside 3.9 tiles - the frame a kite should own.
    // Change-only, so the trace shows when the march (or the tail)
    // eats our hard-won gap instead of shooting or kiting.
    Maff.minBy(unit.matchups.threats.view.filter(t => t.alive && t.likelyStillThere))(
      unit.pixelDistanceEdge(_)).foreach(foe => {
      val foeTiles = unit.pixelDistanceEdge(foe) * Maff.inv32
      if (foeTiles < walkTowardFoeTiles && unit.speedApproaching(foe.pixel) > 0) {
        val key = (unit.id, "walktofoe")
        val now = f"foe=$foeTiles%.1f cd=${unit.cooldownLeft} act=${unit.agent.lastAction.getOrElse("-")} ord=${unit.order}"
        if (walkTowardNote.getOrElse(key, "") != now) {
          walkTowardNote(key) = now
          With.logger.debug(f"TOWARDFOE $frame ${unit.id} $now")
        }
      }
    })
    if (frame % displayCadenceFrames == 0 && With.umsMode) {
      val mateUnit = Maff.minBy(unit.squad.map(_.units.filter(u =>
        u.alive && u.id != unit.id && u.unitClass.isWarrior)).getOrElse(Seq.empty))(
        unit.pixelDistanceCenter(_))
      val mate = mateUnit.map(unit.pixelDistanceCenter(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
      val mateEdge = mateUnit.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
      val mateShow = if (mate < Double.PositiveInfinity) f"$mate%.1f" else "-"
      val mateEdgeShow = if (mateEdge < Double.PositiveInfinity) f"$mateEdge%.2f" else "-"
      val gapShow = if (gap < Double.PositiveInfinity) f"$gap%.1f" else "-"
      With.logger.debug(f"LINEGAP $frame ${unit.id} foe=$gapShow mate=$mateShow mateE=$mateEdgeShow cd=${unit.cooldownLeft} act=${unit.agent.lastAction.getOrElse("-")} ord=${unit.order} spd=${unit.speed}%.1f inrng=${unit.matchups.targetsInRange.size}")
    }
  }

  private def finalizeFrame(): Unit = {
    if (curFrame < 0 || curFrame > formingWindowFrames || curGaps.isEmpty) {
      curGaps.clear()

      return
    }

    val gaps = curGaps.map(_._2).toSeq
    val (mean, devSum, maxDev) = stats(gaps)
    windowFrames += 1
    windowMeanSum += mean
    windowDevSum += devSum
    if (maxDev > worstDev) {
      worstDev = maxDev
      worstFrame = curFrame
      worstUnit = curGaps.maxBy(g => math.abs(g._2 - mean))._1
    }
    for ((id, g) <- curGaps) {
      unitGapSum(id) = unitGapSum.getOrElse(id, 0.0) + g
      unitGapN(id) = unitGapN.getOrElse(id, 0) + 1
    }
    curGaps.clear()
  }

  def summary(): String = {
    finalizeFrame()
    if (windowFrames == 0) return "### Line gap: none"

    val meanGap = windowMeanSum / windowFrames
    val meanDev = windowDevSum / windowFrames
    val perUnit = unitGapSum.toSeq.sortBy(_._1).map { case (id, s) =>
      f"#$id=${s / unitGapN(id)}%.1f"
    }.mkString(" ")

    f"### Line gap: first3s frames=$windowFrames mean=$meanGap%.1f dev/frame=$meanDev%.1f maxdev=$worstDev%.1f @f$worstFrame #$worstUnit | $perUnit"
  }
}
