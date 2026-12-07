package Debugging

import Lifecycle.PerGame
import ProxyBwapi.Orders

import scala.collection.mutable

/**
 * Wasted-volley ledger (kite discipline, owner direction: never yield
 * ground for free): frames where a warrior's gun is loaded and a
 * hittable enemy stands inside its reach, yet the frame ends moving -
 * or the gun stands loaded, still and silent past a full period with
 * an enemy at the edge. Read after the dispatch owns the frame's end:
 * judging the pre-dispatch order counts every volley fired after a
 * step as waste, even though the shot landed. Per-game state (reset
 * with the rest); read the summary, not the frames.
 */
object VolleyWaste extends PerGame {

  private val wastedFrames = new mutable.HashMap[Int, Int]()
  private val wastedMoveFrames = new mutable.HashMap[Int, Int]()
  private val wastedStuckFrames = new mutable.HashMap[Int, Int]()
  private val wastedIdleFrames = new mutable.HashMap[Int, Int]()
  private val classById = new mutable.HashMap[Int, String]()
  private val orderSince = new mutable.HashMap[Int, (String, Int)]()
  private val wasteStreak = new mutable.HashMap[Int, Int]()

  override def reset(): Unit = {
    wastedFrames.clear()
    wastedMoveFrames.clear()
    wastedStuckFrames.clear()
    wastedIdleFrames.clear()
    classById.clear()
    orderSince.clear()
    wasteStreak.clear()
  }

  /**
   * Forgone-volley predicate (pure numbers and strings for the suite):
   * a loaded gun with an enemy inside gun range plus the four-tile band
   * that ends the frame on a movement order - unless the hull is
   * leaving (owner order, FightFlow Retreat): a withdrawing gun walks
   * home instead of standing to shoot, so the walk is the verdict,
   * never waste. Attack orders shoot, holds and stops auto-fire - only
   * walking past the volley counts.
   */
  def isForgone(cooldownLeft: Int, hasHittable: Boolean, order: String, isWarrior: Boolean, retreating: Boolean = false): Boolean =
    isWarrior && hasHittable && cooldownLeft <= 0 && ! retreating &&
      (order == Orders.Move || order.startsWith("MoveTo"))

  /**
   * Stuck-gun predicate (owner order: a ready gun with an enemy in the
   * bonus band that stands silent is a forgone volley too): loaded,
   * enemy inside gun range plus four tiles, standing still, and silent
   * past a full period plus latency. Judged by gun events, never by
   * orders - a hold that auto-fires never counts, whatever it is
   * called.
   */
  /**
   * Bonus reach, in tiles (owner order): an enemy this far past our gun
   * still counts for waste - a loaded gun walking or standing silent
   * with a victim four steps out is a forgone volley, not maneuver.
   * Charge kept hulls moving just outside true range forever without
   * firing, and the ledger never saw them.
   */
  /** Idle-blade window, in frames (owner order, 4+3Zeal): an attack
   * this recent anywhere in the pack means the pack fights - a blade
   * standing silent through it donates its volleys, whatever its own
   * gun says. */
  val meleeIdleWindowFrames: Int = 30

  /**
   * Fleeing-hull floor, in total HP (owner order): a hull this hurt is
   * almost certainly running, not dueling - its loaded gun never bills
   * a volley here or in the starvation ledger. Dying hulls donate
   * their shots walking home either way; counting them would blame
   * the duel for the retreat.
   */
  val fleeingHp: Int = 40

  val bonusReachTiles: Double = 4.0

  /**
   * In bonus reach (pure pixels for the suite): inside gun range plus
   * the four-tile band. Negative means already hittable; past the band
   * means a real walk, not a forgone volley.
   */
  def inBonusReach(pixelsToGetInRange: Double): Boolean =
    pixelsToGetInRange <= bonusReachTiles * 32.0

  def isStuckGun(
    cooldownLeft: Int,
    hasHittableNear: Boolean,
    standingStill: Boolean,
    framesSinceAttack: Int,
    periodFrames: Int,
    latencyFrames: Int,
    isWarrior: Boolean): Boolean =
    isWarrior && hasHittableNear && cooldownLeft <= 0 && standingStill &&
      framesSinceAttack > periodFrames + latencyFrames

  /**
   * Idle-blade predicate (owner order, 4+3Zeal, pure flags for the
   * suite): a melee warrior whose pack attacked inside the window,
   * going nowhere for a full period and silent past it - the Close
   * stander the speed ledger never sees (arrival jitter keeps the
   * speed above zero and the pixels churning while the hull never
   * leaves the tile) and the pixel ledger forgives (a pixel of drift
   * resets it). Coarse drift over the lookback decides, never the
   * instantaneous pixel - between-volley plants shoot inside the
   * period and chasers displace, only the silent stander reads idle.
   */
  def isIdleBlade(
    isMelee: Boolean,
    isWarrior: Boolean,
    squadFoughtRecently: Boolean,
    movedTilesLookback: Double,
    framesSinceAttack: Int,
    periodFrames: Int,
    latencyFrames: Int,
    retreating: Boolean = false): Boolean =
    isWarrior && isMelee && squadFoughtRecently && ! retreating &&
      movedTilesLookback < idleDriftTiles &&
      framesSinceAttack > periodFrames + latencyFrames

  /** Idle drift, in tiles (owner order, 4+3Zeal): displacement inside
   * this over the lookback below still reads standing - a hull that
   * never leaves its tile donates its volleys, jitter or not. */
  val idleDriftTiles: Double = 0.5

  /** Idle lookback, in frames (owner order, 4+3Zeal): one full volley
   * period of going nowhere is standing, not maneuver. */
  val idleLookbackFrames: Int = 24

  /**
   * Stale orders only (pure frames for the suite): an order takes
   * latency to apply, so the frame that issues a move past a firing
   * gun still reads Move while the volley it ordered lands. Count the
   * move only once it sticks past the application window - a glued
   * Move that never shoots.
   */
  def isStaleOrder(sinceFrame: Int, nowFrame: Int, staleFrames: Int): Boolean =
    nowFrame - sinceFrame >= staleFrames

  def bump(unitId: Int, unitClass: String, cooldownLeft: Int, hasHittable: Boolean, order: String, isWarrior: Boolean,
    frame: Int = Lifecycle.With.frame, staleFrames: Int = 3, retreating: Boolean = false,
    hasHittableNear: Boolean = false, standingStill: Boolean = false,
    framesSinceAttack: Int = 0, periodFrames: Int = Int.MaxValue, latencyFrames: Int = 0,
    isMelee: Boolean = false, squadFought: Boolean = false, movedTilesLookback: Double = Double.PositiveInfinity,
    totalHealth: Int = Int.MaxValue): Unit = {
    // Fleeing hulls bill nothing (owner order): nearly dead means
    // running, not dueling - the gun it carries home counts nowhere.
    if (totalHealth <= fleeingHp) return

    orderSince.get(unitId) match {
      case Some((lastOrder, _)) if lastOrder == order =>
      case _ => orderSince(unitId) = (order, frame)
    }
    val sinceFrame = orderSince(unitId)._2
    val stale = isStaleOrder(sinceFrame, frame, staleFrames)
    val forgone = isForgone(cooldownLeft, hasHittable, order, isWarrior, retreating) && stale
    val stuck = isStuckGun(cooldownLeft, hasHittableNear, standingStill, framesSinceAttack, periodFrames, latencyFrames, isWarrior) && stale
    val idle = isIdleBlade(isMelee, isWarrior, squadFought, movedTilesLookback, framesSinceAttack, periodFrames, latencyFrames, retreating) && stale
    if ( ! forgone && ! stuck && ! idle) {
      wasteStreak.remove(unitId)

      return
    }
    // Lone flickers are order latency, not skipped volleys: a frame that
    // fires right after a step reads Move while the shot is already out.
    // Only a repeated stale Move donates volleys on purpose.
    val streak = wasteStreak.getOrElse(unitId, 0) + 1
    wasteStreak(unitId) = streak
    if (streak < 2) return

    wastedFrames(unitId) = wastedFrames.getOrElse(unitId, 0) + 1
    if (forgone) wastedMoveFrames(unitId) = wastedMoveFrames.getOrElse(unitId, 0) + 1
    if (stuck) wastedStuckFrames(unitId) = wastedStuckFrames.getOrElse(unitId, 0) + 1
    if (idle) wastedIdleFrames(unitId) = wastedIdleFrames.getOrElse(unitId, 0) + 1
    classById(unitId) = unitClass
  }

  /** Top offenders for the end-of-game box, plus the army totals behind
    * them - three names never show a silent majority. Raw text: the
    * batch rollup keeps the whole line. */
  def summary(maxRows: Int = 3): String = {
    if (wastedFrames.isEmpty) return "### Volley waste: none"

    val total = wastedFrames.values.sum
    val top = wastedFrames.toSeq.sortBy(-_._2).take(maxRows)
      .map { case (id, frames) => s"${classById.getOrElse(id, "?")} #$id ${frames}f (move ${wastedMoveFrames.getOrElse(id, 0)}f, stuck ${wastedStuckFrames.getOrElse(id, 0)}f, idle ${wastedIdleFrames.getOrElse(id, 0)}f)" }
      .mkString(", ")
    f"### Volley waste: $top | ${wastedFrames.size} hulls, ${total}f total"
  }

  /** Worst single-unit total, for suites. */
  def worstTotal: Int =
    if (wastedFrames.isEmpty) 0 else wastedFrames.values.max
}
