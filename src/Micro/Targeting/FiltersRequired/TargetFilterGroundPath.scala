package Micro.Targeting.FiltersRequired

import Lifecycle.With
import Micro.Targeting.TargetFilter
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Ground-path gate (owner order, UMS endgame): on scenario maps a
 * land unit never acquires a target it cannot walk to - sealed or
 * lava-ringed pockets otherwise pin the army at the barrier while
 * reachable enemies live, and the map never concludes. Flying
 * hulls, loaded cargo and air targets are exempt (no land route
 * needed to fight them); non-UMS maps are exempt (ladder geography
 * and the march own reachability there). Pure kernel `mayAcquire`
 * carries the flags for the suite; the seam reads the live
 * region-path distance only when the gate applies (by-name).
 */
object TargetFilterGroundPath extends TargetFilter {

  def mayAcquire(umsMode: Boolean, airborne: Boolean, targetFlying: Boolean, reachable: => Boolean): Boolean =
    ! umsMode || airborne || targetFlying || reachable

  override def legal(actor: FriendlyUnitInfo, target: UnitInfo): Boolean =
    mayAcquire(
      umsMode      = With.umsMode,
      airborne     = actor.flying || actor.loaded,
      targetFlying = target.flying,
      reachable    = actor.hasGroundPathTo(target))
}
