package Micro.Actions.Combat.Maneuvering

import Mathematics.Maff
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Nearest-shot helper (shared tail of the engage behaviours): issue the
 * attack order at the nearest candidate unless already on it. One home so
 * the "shoot the nearest hittable" shape cannot drift apart again.
 * (Ported from f/step-a Shared.NearestShot; weakestGun added with the
 * wall-in port - ProtossWallIn chews the weakest gun first.)
 */
object NearestShot {

  def take(unit: FriendlyUnitInfo, label: String, candidates: Iterable[UnitInfo]): Boolean =
    pick(candidates, (t: UnitInfo) => unit.pixelDistanceEdge(t)).map(target => {
      unit.agent.act(label)
      if ( ! unit.orderTarget.contains(target)) {
        unit.agent.toAttack = Some(target)
        Commander.attack(unit)
      }

      true
    }).getOrElse(false)

  /** Pure pick behind the shared tail: the best-ranked candidate, if any. Pinned; take adds the order. */
  def pick[T](candidates: Iterable[T], rankBy: T => Double): Option[T] =
    Maff.minBy(candidates)(rankBy)

  /** Weakest hittable gun (pure pick, wall-in port): the most
    * wounded defensive building - volleys finish it fastest
    * instead of chewing masonry past the guns. */
  def weakestGun(inReach: Iterable[UnitInfo]): Option[UnitInfo] =
    Maff.minBy(inReach.view.filter(u =>
      u.unitClass.isBuilding && u.unitClass.isStaticDefense))(_.totalHealth)
}
