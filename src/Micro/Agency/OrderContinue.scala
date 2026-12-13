package Micro.Agency

import ProxyBwapi.Orders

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
   * Drill order commitment, in frames (owner order): while the squad
   * drills, a hull ordered to move or attack moments ago keeps its
   * order - re-issuing every wake resets BW acceleration and the hull
   * never builds speed, hanging for hundreds of frames instead of
   * finishing the walk. Same vintage as the sleep that usually covers
   * it; this closes the door outright.
   */
  val drillCommitFrames: Int = 2

  /**
   * Drill order commitment (pure frames for the suite, owner order):
   * a drilling hull whose last move/attack order is younger than the
   * window above keeps it instead of trading it for a twin - dodges,
   * new victims and arrived goals always go through (their vintage
   * differs), only the twin-swap waits out the clock.
   */
  def holdsDrillOrder(drilling: Boolean, lastWasTravelOrAttack: Boolean, framesSinceOrder: Int): Boolean =
    drilling && lastWasTravelOrAttack && framesSinceOrder < drillCommitFrames

  /**
   * Travel-or-attack orders (pure strings for the suite, owner order):
   * the locomotion and attack doors the commitment covers - holds and
   * stops end frames instead of starting them, so they never wait.
   */
  def isTravelOrAttackOrder(order: String): Boolean =
    order == Orders.Move || order == Orders.AttackMove || order == Orders.Patrol ||
      order == Orders.AttackUnit || order == Orders.AttackTile

  /**
   * Drill-freeze rejoin exemption (pure tiles for the suite, owner
   * order, 16Drag rear deadlock): the freeze keeps drilling hulls from
   * walking out at the foe, never from walking home - a destination
   * nearer to the own pack than the hull stands is a rejoin, not a
   * charge, so the freeze stands down for it. Lateral and outward
   * goals keep today's veto; non-closing goals never veto either way.
   */
  def drillFreezeVetoes(closesOnFoe: Boolean, toPackDistTiles: Double, unitPackDistTiles: Double): Boolean =
    closesOnFoe && toPackDistTiles >= unitPackDistTiles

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
