package ProxyBwapi.UnitTracking

import Lifecycle.With
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

import scala.collection.mutable

final class ScarabTracker {
  private val byReaver = mutable.Map.empty[Int, UnitInfo]
  // Reverse attribution (owner order 2026-12-27): scarab id ->
  // launching Reaver id, kept for the whole game (ids never repeat)
  // so scarab kills/debits book to their parent even though the
  // scarab itself is long gone by the time its kill lands.
  private val byScarab = mutable.Map.empty[Int, Int]

  def launchedBy(reaver: UnitInfo): Option[UnitInfo] = byReaver.get(reaver.id).filter(_.alive)

  def reaverOfScarab(scarabId: Int): Option[Int] = byScarab.get(scarabId)

  /** Returns the launching Reaver id on an unambiguous match. */
  def onUnitCreate(scarab: FriendlyUnitInfo, units: Iterable[FriendlyUnitInfo]): Option[Int] = {
    if (!Protoss.Scarab(scarab)) return None

    byReaver.retain((_, existing) => existing.alive)

    // BWAPI exposes launched Scarabs, but not their parent. Match only an unambiguous
    // launch: a fresh firing cooldown (not the 30-frame landing cooldown), within
    // 32 pixels of the Scarab's spawn point, which is 25 pixels ahead of its Reaver.
    val firing = units.filter(u =>
      Protoss.Reaver(u) && ! u.loaded && u.lastFrameStartingAttack == With.frame && u.cooldownRaw > 30)
    val candidates = firing.filter(_.pixel.pixelDistanceSquared(scarab.pixel) <= 32 * 32).toVector
    if (candidates.size == 1) {
      byReaver(candidates.head.id) = scarab
      byScarab(scarab.id) = candidates.head.id
      Some(candidates.head.id)
    } else None
  }
}
