package Micro.Actions.Combat.Decisioning.Combat

import Information.Geography.{BaseLocations, Distances}
import Mathematics.Maff
import Micro.Actions.Combat.Maneuvering.DOdge
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Dodge gate (owner order): one home for the dodge discipline both the
 * maneuver and the technique read - close to our own main a nearly
 * ready gun holds instead of shuffling, past the natural-choke radius
 * or while the gun is still cooling dodging proceeds. The kernel
 * (DOdge.shouldDodge) owns the numbers; this seam only reads the
 * field the same way twice instead of once per caller.
 */
object DodgeGate {

  def shouldDodge(unit: FriendlyUnitInfo): Boolean =
    DOdge.shouldDodge(
      BaseLocations.main.map(base => unit.pixelDistanceCenter(base.heart.center) * Maff.inv32).getOrElse(Double.PositiveInfinity),
      Distances.naturalChokeToMainBase(),
      unit.cooldownLeft)
}
