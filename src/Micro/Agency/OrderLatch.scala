package Micro.Agency

/**
 * Order continuity (owner order: the door owns the frame, the legs
 * never re-vote it): once a go order issues, stand orders stand down
 * through the flap window unless a release fires - arrival, contact,
 * stuck or retreat. Holds issue only while the hull moves and spaced
 * past five frames (a standing hull never re-holds itself into a
 * stall); attacks re-issue only at a true geometric firing solution
 * with the gun ready, never at grid ghosts on the edge. Pure numbers
 * for the suite; staged for the leg-level latch (no readers yet),
 * so no two legs can ever flap the frame again once it wires the
 * door, whatever their gates say.
 */
object OrderLatch {

  /** Latch window, in frames: the flap window, one number. */
  val flapWindowFrames: Int = Debugging.FlapLedger.gapFrames

  /** Hold spacing, in frames (owner order): no Hold inside this of the
    * previous stand - a Hold every wake is a stall, not station. */
  val holdSpacingFrames: Int = 5

  /**
   * Go keeps the door (pure frames for the suite): a go issued inside
   * the window still owns the frame - stand orders wait their turn.
   */
  def holdsGo(framesSinceGo: Int): Boolean =
    framesSinceGo <= flapWindowFrames

  /**
   * Go releases (pure flags for the suite): arrival hands the frame
   * back, contact hands it to the duel, stuck hands it to recovery,
   * retreats walk out - everything else keeps walking.
   */
  def releasesGo(arrived: Boolean, enemyInRange: Boolean, stuck: Boolean, retreating: Boolean): Boolean =
    arrived || enemyInRange || stuck || retreating

  /**
   * Hold issues (pure flags for the suite, owner order): a moving hull
   * may hold spaced past five - never a standing hull, never a Hold
   * every wake. Arrival carve-out (owner order): a hull sitting at its
   * firing position with a hittable foe plants instead of starving -
   * the strict rule contradicted VolleyHold at the standoff
   * (StarEngine 0 plants after arrival, UMS 0-3 with doubled losses),
   * so the rim plants while ghosts never do.
   */
  def allowsHold(wasMoving: Boolean, arrived: Boolean, enemyInRange: Boolean, framesSinceStand: Int): Boolean =
    (wasMoving || (arrived && enemyInRange)) && framesSinceStand > holdSpacingFrames

  /**
   * Attack re-issues (pure flags for the suite): only at a true
   * geometric firing solution with the gun ready - grid ghosts and
   * cooling guns keep walking instead of re-attacking the edge.
   */
  def allowsAttack(geometricallyInRange: Boolean, gunReady: Boolean): Boolean =
    geometricallyInRange && gunReady

  /**
   * Door mapping (pure issuer for the suite): every duel door reads as
   * exactly one order kind, everything else bypasses the latch -
   * workers, transports and abilities never stand down here.
   */
  def kindOf(issuer: OrderIssuer.Issuer): Option[Debugging.FlapLedger.OrderKind] =
    issuer match {
      case OrderIssuer.MoveStep       => Some(Debugging.FlapLedger.MoveKind)
      case OrderIssuer.MoveAttackMove => Some(Debugging.FlapLedger.AttackMoveKind)
      case OrderIssuer.MovePatrol     => Some(Debugging.FlapLedger.MoveKind)
      case OrderIssuer.MoveStop       => Some(Debugging.FlapLedger.HoldKind)
      case OrderIssuer.MoveHold       => Some(Debugging.FlapLedger.HoldKind)
      case OrderIssuer.EngageAttack   => Some(Debugging.FlapLedger.AttackKind)
      case _                          => None
    }
}
