package Micro.Targeting.FiltersRequired

import Lifecycle.With
import Mathematics.Maff
import Micro.Targeting.TargetFilter
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.UnitFilters.IsWorker

/**
 * Dragoon static-first (required filter, owner order, BetaStar grind):
 * dragoons that chewed through a Protoss wall kept shooting workers
 * while the cannon next to them kept shooting back - a lost fight.
 * With a hittable enemy defensive building in reach the dragoon takes
 * the gun, never the masons: workers stay legal only inside a tile
 * and a half, where they are already on top of the gun and probably
 * the ones shooting it. Cannons and Sunken/Spores in Protoss and Zerg
 * games; other masonry keeps today's scoring.
 */
object TargetFilterDragoonStaticFirst extends TargetFilter {

  /** Workers past this, in tiles, never outrank a hittable gun. */
  val workerFreeTiles: Double = 1.5

  /** A worker inside this is already on top of us: self-defense stays legal. */
  def workerClose(workerTiles: Double): Boolean =
    workerTiles <= workerFreeTiles

  /**
   * Worker veto (pure tiles for the suite): with a hittable enemy gun
   * in reach, a far worker is not a legal pick - the dragoon shoots
   * the gun instead. No gun in reach, no veto.
   */
  def workerVetoed(
    isDragoon: Boolean,
    vsZergProtoss: Boolean,
    staticInRange: Boolean,
    targetIsWorker: Boolean,
    workerTiles: Double): Boolean =
    isDragoon && vsZergProtoss && staticInRange && targetIsWorker && ! workerClose(workerTiles)

  override def legal(attacker: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    if ( ! Protoss.Dragoon(attacker)) return true
    val foeStatic = Maff.minBy(attacker.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isStaticDefense &&
        e.isAny(Zerg.SunkenColony, Zerg.SporeColony, Protoss.PhotonCannon)))(
      attacker.pixelDistanceEdge(_))
    val staticInRange = foeStatic.exists(gun => attacker.inRangeToAttack(gun))
    ! workerVetoed(
      isDragoon     = true,
      vsZergProtoss = With.enemies.exists(e => e.isZerg || e.isProtoss),
      staticInRange = staticInRange,
      targetIsWorker = IsWorker(target),
      workerTiles   = attacker.pixelDistanceEdge(target) * Maff.inv32)
  }
}
