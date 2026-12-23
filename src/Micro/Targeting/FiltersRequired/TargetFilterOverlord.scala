package Micro.Targeting.FiltersRequired

import Lifecycle.With
import Micro.Targeting.{OverlordSnipe, TargetFilter}
import ProxyBwapi.Races.Zerg
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets

import scala.collection.mutable

/**
 * Required Overlord filter: everything else shoots first. An Overlord is
 * only a legal target inside our firing range while no enemy combat unit
 * we can hit is within eight tiles - combat units outrank it, so the
 * army never chases a fleeing Overlord out of a fight it was winning.
 * Corsairs keep their hunting: ground enemies they cannot hit do not
 * suppress the Overlord. (Ported from f/step-a.)
 */
object TargetFilterOverlord extends TargetFilter {

  // Suppressor verdicts memoized per attacker per frame: Target.best
  // re-runs filters per stratum, and the scan is the priciest legal().
  private var scanFrame: Int = -1
  private val combatNearByAttacker = mutable.HashMap[Int, Boolean]()

  override def legal(attacker: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    if ( ! Zerg.Overlord(target)) return true

    OverlordSnipe.allowed(
      overlordInRange = attacker.inRangeToAttack(target),
      combatNear = combatNear(attacker, target.id))
  }

  private def combatNear(attacker: FriendlyUnitInfo, overlordId: Int): Boolean = {
    if (scanFrame != With.frame) {
      scanFrame = With.frame
      combatNearByAttacker.clear()
    }
    combatNearByAttacker.getOrElseUpdate(attacker.id,
      attacker.matchups.enemies.exists(e =>
        e.id != overlordId
          && ! Zerg.Overlord(e)
          && AliveEnemyTargets.isValidTargetFor(attacker, e)
          && e.unitClass.attacksOrCastsOrDetectsOrTransports
          && OverlordSnipe.withinSuppressorTiles(attacker.pixelDistanceEdge(e))
          && attacker.canAttack(e)
          && TargetFilterFocus.legal(attacker, e)))
  }
}
