package Micro.Actions.Combat.Maneuvering

import Mathematics.Maff
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Nearest-shot helper (shared tail of the engage behaviours): issue the
 * attack order at the nearest candidate unless already on it. One home so
 * the "shoot the nearest hittable" shape cannot drift apart again.
 * (Ported from f/step-a Shared.NearestShot, take/pick only - the
 * static-fight picks have no consumer in this tree's Fight chain.)
 */
object NearestShot {

  def take(unit: FriendlyUnitInfo, label: String, candidates: Iterable[UnitInfo]): Boolean =
    take(unit, label, candidates, unit.pixelDistanceEdge(_))

  def take(unit: FriendlyUnitInfo, label: String, candidates: Iterable[UnitInfo], rankBy: UnitInfo => Double): Boolean =
    pick(candidates, rankBy).map(target => {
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
}
