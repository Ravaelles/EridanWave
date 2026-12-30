package Micro.Actions.Basic

import Lifecycle.With
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Unstick extends Action {

  /** Frames of position stillness Unstick requires (owner order
    * 2026-12-22): seeminglyStuck's attack counter climbs while a
    * unit is merely maneuvering in range (turning, spacing, target
    * switching) without firing - measured counters on 8Drag rose
    * on moving hulls, and the stop() then interrupted the maneuver
    * (the visible Idle->Unstick->lurch). A wedged unit by definition
    * has not changed position; require twelve still frames so the
    * stop only ever fires on a genuinely wedged hull (owner order
    * 2026-12-30: any position change inside the last twelve
    * frames means maneuvering, never wedged). The move
    * counter already implies 24 still frames, so true wedges are
    * unaffected. */
  val wedgeWindowFrames: Int = 12

  /** Per-hull Unstick cooldown, in frames (owner order
    * 2026-12-30): at most one Unstick per hundred frames per
    * hull - choke traces showed stop cycles every ~30-80
    * frames with the army wedged at the choke doing nothing
    * but churning. */
  val unstickCooldownFrames: Int = 100

  /** Cooldown kernel (pure frames for the suite). */
  def unstickCooldownReady(framesSinceLastUnstick: Int): Boolean =
    framesSinceLastUnstick >= unstickCooldownFrames

  private val lastUnstickFrameByUnit = scala.collection.mutable.HashMap.empty[Int, Int]

  /** Per-game reset (review fix): wired into CherryVis.initialize
    * with the other memos - stamps from a previous game in one
    * JVM must not gate new hulls (ids recycle across games). */
  def reset(): Unit = lastUnstickFrameByUnit.clear()

  /** Frames since this hull's last Unstick (seam): never-fired
    * and frame-restart (a stored stamp from a previous game in
    * this JVM reads as never) both report ready. */
  private def framesSinceLastUnstick(unit: FriendlyUnitInfo): Int =
    lastUnstickFrameByUnit.get(unit.id) match {
      case Some(last) => framesSinceUnstickStamp(last, With.frame)
      case _ => Int.MaxValue
    }

  /** Stamp age (pure frames for the suite): a stamp from a
    * previous game in this JVM (frame restarted below the
    * stamp) reads as never unstuck. */
  def framesSinceUnstickStamp(lastStampFrame: Int, frame: Int): Int =
    if (lastStampFrame <= frame) frame - lastStampFrame else Int.MaxValue

  /** Pure wedge predicate (suite-pinned): stuck AND still AND not
    * merely queued behind a friendly hull (owner order 2026-12-26,
    * Terminus trace: whole army stop-started every ~26 frames at a
    * choke it was physically queueing through - allyAhead suppresses
    * the stop so the queue keeps creeping forward instead of
    * resetting its move order every cycle). allyAhead is BY-NAME
    * (review fix): the ally scan runs only for hulls already proven
    * stuck and still, never for every eligible hull every frame. */
  def isWedged(seeminglyStuck: Boolean, movedRecently: Boolean, allyAhead: => Boolean = false): Boolean =
    seeminglyStuck && ! movedRecently && ! allyAhead

  /** Queue read (pure pixels for the suite): an ally within
    * `maxDistPx` center distance lying generally toward the
    * destination (cosine above ~60 degrees) - the hull is behind
    * friendly bodies, not wedged on terrain. */
  def queuedBehindAlly(allyDx: Double, allyDy: Double, destDx: Double, destDy: Double,
                       maxDistPx: Double = 64.0): Boolean = {
    val allyLen = math.hypot(allyDx, allyDy)
    val destLen = math.hypot(destDx, destDy)
    allyLen > 0.0 && allyLen <= maxDistPx && destLen > 0.0 &&
      (allyDx * destDx + allyDy * destDy) / (allyLen * destLen) > 0.5
  }

  /** Ally-ahead seam: any living ally directly ahead toward the
    * current destination pixel that itself moved inside the stuck
    * counter's own window (24 frames) - a parked ally (dressed on
    * its slot) ahead does not make this hull a queue; a genuinely
    * wedged hull behind dressers still stops (review fix). Allies
    * read as UnitInfo here, so movement is the pixel-history read,
    * not the friendly-only Agent flag. */
  private def allyAhead(unit: FriendlyUnitInfo): Boolean = {
    val dest = unit.agent.destinationNext()
    val destDx = (dest.x - unit.pixel.x).toDouble
    val destDy = (dest.y - unit.pixel.y).toDouble
    unit.matchups.allies.exists(ally =>
      ally.alive && ! ally.flying &&
        ally.pixelDistanceSquared(ally.previousPixel(24)) > 0 &&
        queuedBehindAlly(ally.pixel.x - unit.pixel.x, ally.pixel.y - unit.pixel.y, destDx, destDy))
  }

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.canMove
    && ! unit.flying
    && ! unit.loaded
    && ! unit.unitClass.floats
    && ! Protoss.Reaver(unit)
    && unit.canAttack
    && unstickCooldownReady(framesSinceLastUnstick(unit))
    && isWedged(
      unit.seeminglyStuck,
      movedRecently = unit.pixelDistanceSquared(unit.previousPixel(wedgeWindowFrames)) > 0,
      allyAhead = allyAhead(unit))
  )
  
  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    lastUnstickFrameByUnit(unit.id) = With.frame
    Commander.stop(unit)
  }
}
