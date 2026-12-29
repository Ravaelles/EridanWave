package Micro.Actions

/**
 * Verdict of a unit-controlling dispatch (one per frame per dispatch):
 * either this behavior owns the frame or it declines and the next one
 * runs. The type - never a bare boolean - is the contract: a dispatch
 * that controls a unit answers in UnitControl, so a new behavior that
 * forgets its verdict does not compile, and every claimed frame carries
 * its owner's name through the chain credit beside it. No third state:
 * ownership is binary per frame; soft claims compose outside the frame.
 * A claim may also carry its typed decision (UnitDecision) - the
 * greppable name of what was decided, written by the leg that issued
 * the order and stamped by the stage template.
 */
sealed abstract class UnitControl(val claimed: Boolean) {

  /** Typed decision of a claimed frame, when the leg named one. */
  def decisionKind: Option[UnitDecision] = None
}

object UnitControl {

  /** This behavior owns the frame: it issued orders, held, or shot. */
  case object Claimed extends UnitControl(true)

  /** This behavior did nothing: the next claimant runs instead. */
  case object Declined extends UnitControl(false)

  /** This behavior owns the frame and names what it decided. */
  final case class Decided(kind: UnitDecision) extends UnitControl(true) {

    override def decisionKind: Option[UnitDecision] = Some(kind)
  }

  /** Lift a legacy boolean verdict into the contract. */
  def claimedIf(ownsFrame: Boolean): UnitControl =
    if (ownsFrame) Claimed else Declined

  /** Lift a boolean verdict together with its typed decision. */
  def claimedIf(ownsFrame: Boolean, decision: UnitDecision): UnitControl =
    if (ownsFrame) Decided(decision) else Declined

  /** A claimed frame with its typed decision attached. */
  def decided(decision: UnitDecision): UnitControl =
    Decided(decision)
}
