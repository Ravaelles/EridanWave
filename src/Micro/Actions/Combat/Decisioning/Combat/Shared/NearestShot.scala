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
}
