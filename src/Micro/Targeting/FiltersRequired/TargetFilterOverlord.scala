package Micro.Targeting.FiltersRequired

import Micro.Targeting.{OverlordSnipe, TargetFilter}
import ProxyBwapi.Races.Zerg
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Required Overlord filter: everything else shoots first. An Overlord is
 * only a legal target inside our firing range while no enemy combat unit
 * we can hit is within eight tiles - combat units outrank it, so the
 * army never chases a fleeing Overlord out of a fight it was winning.
 * Corsairs keep their hunting: ground enemies they cannot hit do not
 * suppress the Overlord. (Ported from f/step-a.)
 */
object TargetFilterOverlord extends TargetFilter {

  override def legal(attacker: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    if ( ! Zerg.Overlord(target)) return true

    val combatNear = attacker.matchups.enemies.exists(e =>
      e.id != target.id
        && ! Zerg.Overlord(e)
        && e.unitClass.attacksOrCastsOrDetectsOrTransports
        && attacker.canAttack(e)
        && attacker.pixelDistanceEdge(e.pixel) <= OverlordSnipe.combatNearTiles * 32.0)
    OverlordSnipe.allowed(
      overlordInRange = attacker.inRangeToAttack(target),
      combatNear = combatNear)
  }
}
