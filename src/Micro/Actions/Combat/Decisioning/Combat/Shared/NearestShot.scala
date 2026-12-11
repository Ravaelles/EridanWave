package Micro.Actions.Combat.Decisioning.Combat.Shared

import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Nearest-shot helper (shared tail of the engage behaviours): issue the
 * attack order at the nearest candidate unless already on it. One home so
 * the "shoot the nearest hittable" shape cannot drift apart again: a fifth
 * behaviour that shoots the nearest thing costs one line. Callers pass a
 * non-empty list (their gates already checked); an empty list shoots
 * nothing and reports false instead of crashing on the pick.
 */
object NearestShot extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def take(unit: FriendlyUnitInfo, label: String, candidates: Iterable[UnitInfo]): Boolean =
    take(unit, label, candidates, unit.pixelDistanceEdge(_))

  def take(unit: FriendlyUnitInfo, label: String, candidates: Iterable[UnitInfo], rankBy: UnitInfo => Double): Boolean = {
    pick(candidates, rankBy).map(target => {
      if ( ! unit.orderTarget.contains(target)) {
        unit.agent.act(label)
        Commander.attack(unit, target)
      }

      true
    }).getOrElse(false)
  }

  /** Pure pick behind the shared tail: the best-ranked candidate, if any. Pinned; take adds the order. */
  def pick(candidates: Iterable[UnitInfo], rankBy: UnitInfo => Double): Option[UnitInfo] =
    Maff.minBy(candidates)(rankBy)

  /** Weakest hittable gun (pure flags for the suite, owner order): the
    * most wounded defensive building in reach - the weakest gun falls
    * first, so the line spends its volleys where they finish fastest
    * instead of chewing masonry past the guns. */
  def weakestGun(inReach: Iterable[UnitInfo]): Option[UnitInfo] =
    Maff.minBy(inReach.view.filter(u =>
      u.unitClass.isBuilding && u.unitClass.isStaticDefense))(_.totalHealth)

  /**
   * Static-fight pick (pure flags for the suite, owner order): hittable
   * enemy units first (nearest - contact answers contact), then the
   * weakest hittable gun, plain masonry only when nothing else answers -
   * chewing past guns donates the hull. One home, so the wall-in chew
   * and the standoff hold never disagree on what dies first.
   */
  def pickStaticFight(hittable: Iterable[UnitInfo], nearest: UnitInfo => Double): Option[UnitInfo] = {
    val reached = hittable.toSeq
    Maff.minBy(reached.view.filterNot(_.unitClass.isBuilding))(nearest)
      .orElse(weakestGun(reached))
      .orElse(Maff.minBy(reached.view.filter(_.unitClass.isBuilding))(nearest))
  }

  /** Tiered tail (owner order): the static-fight pick above, then the
    * order like take - same no-double-order seam. */
  def takeStaticFight(unit: FriendlyUnitInfo, label: String, hittable: Iterable[UnitInfo]): Boolean =
    pickStaticFight(hittable, unit.pixelDistanceEdge(_)).map(target => {
      if ( ! unit.orderTarget.contains(target)) {
        unit.agent.act(label)
        Commander.attack(unit, target)
      }

      true
    }).getOrElse(false)
}
