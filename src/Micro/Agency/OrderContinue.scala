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
}
