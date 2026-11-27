package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Maintain range from your target (owner order): one stance table for
 * the whole kite family, split by who we are and what presses us.
 * Dragoons always stand off at their gun's edge - distance is life and
 * the volley fires from range. Zealots always stick close and chase
 * ranged guns down instead of yielding a tile - blades win by contact,
 * and every tile yielded to a gun is a free shot donated. The single
 * exception is Zerglings: they surround a standing blade but cannot
 * catch a yielding one, so against lings blades yield ground like guns
 * do. Pure flags for the suite; the behavior reads the stance at the
 * kite gate, so vote and leg agree by construction.
 */
object MaintainRangeFromYourTarget {

  sealed trait Stance
  /** Dragoons: hold the gun's edge, never donate range. */
  case object StandOff extends Stance
  /** Blades vs guns: chase and stick, never yield. */
  case object StickClose extends Stance
  /** Blades vs lings: the only yield a zealot ever makes. */
  case object YieldGround extends Stance

  /**
   * Stance from the duel (pure flags for the suite): dragoons stand off
   * against everything, blades stick close to everything but lings.
   */
  def stance(isDragoon: Boolean, foeIsZergling: Boolean): Stance =
    if (isDragoon) StandOff
    else if (foeIsZergling) YieldGround
    else StickClose

  /** Standoff hulls keep their range game; stickers never enter it. */
  def keepsRange(stance: Stance): Boolean = stance == StandOff

  /** Only yielding blades may take the backward step. */
  def mayYield(stance: Stance): Boolean = stance != StickClose
}
