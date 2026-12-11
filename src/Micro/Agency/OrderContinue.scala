package Micro.Agency

/**
 * Order-continuation course check (no game access): re-issuing a move
 * order resets acceleration, so a far goal that merely drifted should
 * keep cruising instead of resetting every frame. Holds course only
 * past the arrival zone and inside the heading cone; near goals fall
 * back to the caller's exact point check, so kiting, potshots and
 * dodges keep their exact responsiveness - they turn constantly and
 * never cruise.
 */
object OrderContinue {

  /** Inside this cone the heading counts as unchanged, in radians. */
  val headingConeRadians: Double = Math.PI / 4

  /** Closer than this the unit is arriving: the old order coasts in. */
  val arrivalTiles: Double = 4.0

  def holdsCourse(distTiles: Double, headingAligned: Boolean): Boolean =
    distTiles > arrivalTiles && headingAligned

  /**
   * Stale-order guard (owner order, 1DragWounded): a hull that has not
   * moved for two frames is not continuing anywhere - keeping the old
   * order sleeps through volley windows while the chaser closes in.
   * Re-issue instead of coasting on a stale point. Immobile hulls keep
   * today's coast (callers fold canMove into movedRecently).
   */
  def continuesMove(orderIsMove: Boolean, movedRecently: Boolean, orderNearGoal: => Boolean, holdsCourse: => Boolean): Boolean =
    orderIsMove && movedRecently && (orderNearGoal || holdsCourse)

  /**
   * Stale-order guard (owner order, 1DragWounded): a hull that has not
   * moved for two frames is not continuing anywhere - keeping the old
   * order sleeps through volley windows while the chaser closes in.
   * Re-issue instead of coasting on a stale point. Immobile hulls keep
   * today's coast (callers fold canMove into movedRecently).
   */
  def continuesMove(orderIsMove: Boolean, movedRecently: Boolean, orderNearGoal: Boolean, holdsCourse: Boolean): Boolean =
    orderIsMove && movedRecently && (orderNearGoal || holdsCourse)

  /**
   * Attack-move continuity (pure flags for the suite, owner order,
   * 5Drag_v_Lings): a cruising attack-move keeps cruising - same goal
   * on the same heading while moving and unstuck never re-issues, or
   * every re-issue resets acceleration and the chase never closes.
   * Same rule as the move door; auto-acquire keeps the shot either
   * way. Stuck and standing hulls re-issue like the move door does.
   */
  def attackMoveContinues(onGoal: Boolean, movedRecently: Boolean, holdsCourse: Boolean, stuck: Boolean): Boolean =
    onGoal && movedRecently && holdsCourse && ! stuck

  /**
   * Move-issue throttle (owner order): a hull already walking under a
   * Move order re-issues at most every third frame - re-issuing resets
   * BW acceleration, so a column re-deciding every frame never builds
   * speed and mills its flaps. Staggered by unit id so the army never
   * bursts all its orders onto one frame. Explicit interrupts (kite /
   * retreat / dodge overrides) and fresh orders (no Move behind them)
   * bypass - starting to walk stays immediate.
   */
  def moveThrottleAllows(orderIsMove: Boolean, frame: Int, unitId: Int): Boolean =
    ! orderIsMove || (frame + unitId) % 3 == 0

  /**
   * Firing-solution hold (pure numbers for the suite, owner order,
   * 1Drag_v_1Zeal): an ordered attack whose gun is imminent keeps its
   * solution instead of chasing micro-drifts - re-moving to re-aim
   * resets turn and windup and the volley never leaves (f23 ordered in
   * range, f29 closein 5px re-aim cancelled it, damage f49 instead of
   * ~f35). In range holds as before; out of range holds only inside the
   * band while the victim closes - a fleeing victim still gets chased,
   * a far one walked down. Kiting, retreats and dodges keep their
   * explicit interrupt (moveOverriding) untouched.
   */
  def holdsFiringSolution(
    inRange: Boolean,
    beyondTiles: Double,
    closingOnUs: Boolean,
    framesToReady: Int,
    latencyFrames: Int,
    bandTiles: Double): Boolean =
    framesToReady <= latencyFrames + 2 && (inRange || (beyondTiles <= bandTiles && closingOnUs))
}
