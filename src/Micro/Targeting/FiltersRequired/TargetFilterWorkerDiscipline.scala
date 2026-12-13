package Micro.Targeting.FiltersRequired

import Lifecycle.Enemy
import Micro.Targeting.TargetFilter
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Worker discipline (owner order, PvZ/PvP): only Terran workers are worth
 * chasing - SCVs repair the wall we came to break. Protoss and Zerg
 * workers are bait that walks the line past cannons and colonies, so
 * they are legal only inside our own volley reach: we chew what stands
 * under our guns instead of marching past the static defense, and we
 * never chase drones across the base. Pure flags for the suite; the
 * caller feeds the race read and the range.
 */
object TargetFilterWorkerDiscipline extends TargetFilter {

  def workerLegal(vsTerran: Boolean, targetIsWorker: Boolean, inVolleyReach: Boolean): Boolean =
    vsTerran || ! targetIsWorker || inVolleyReach

  def legal(actor: FriendlyUnitInfo, target: UnitInfo): Boolean =
    workerLegal(
      vsTerran        = Enemy.terran(),
      targetIsWorker  = target.unitClass.isWorker,
      inVolleyReach   = actor.inRangeToAttack(target))
}
