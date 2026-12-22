package Micro.Actions.Basic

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
    * has not changed position; require nine still frames so the
    * stop only ever fires on a genuinely wedged hull. The move
    * counter already implies 24 still frames, so true wedges are
    * unaffected. */
  val wedgeWindowFrames: Int = 9

  /** Pure wedge predicate (suite-pinned): stuck AND still. */
  def isWedged(seeminglyStuck: Boolean, movedRecently: Boolean): Boolean =
    seeminglyStuck && ! movedRecently

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.canMove
    && ! unit.flying
    && ! unit.loaded
    && ! unit.unitClass.floats
    && ! Protoss.Reaver(unit)
    && unit.canAttack
    && isWedged(
      unit.seeminglyStuck,
      movedRecently = unit.pixelDistanceSquared(unit.previousPixel(wedgeWindowFrames)) > 0)
  )
  
  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    Commander.stop(unit)
  }
}
