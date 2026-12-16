package Micro.Actions.Protoss.DarkTemplar

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.{Action, UnitControl}
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch
import Utilities.?
import Micro.Actions.Combat.Decisioning.Combat.Shared.{NearestShot}

/**
 * Dark Templar raid (surrounding preemptor, BeDarkTemplar untouched):
 * the brain walks remembered guns down and holds empty ground, so the
 * raid owns the two frames the brain gets wrong. Guns first: a live
 * cannon inside its close band is walked around, never into - unless
 * the shared duel math calls it clearly positive, in which case the
 * brain's chew stands. Workers second: an enemy worker inside a tile
 * and a twentieth always dies first, better than the base and better
 * than holding. One owner per frame: either leg claiming makes the
 * unit unready, so the brain never re-votes the same frame.
 */
object DarkTemplarRaid extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits

  /** Workers this close always die first, in tiles: better than the base. */
  val workerDefaultTiles: Double = 1.05

  def shouldTakeWorker(distTiles: Double): Boolean =
    distTiles <= workerDefaultTiles

  /** Guns are avoided inside the gun-relative band, never dived into:
    * the gun's current reach plus the wound-scaled band - the shared
    * standoff math, so the raid never disagrees with the brain about
    * where the edge sits. */
  def shouldAvoidCannon(distTiles: Double, gunRangeTiles: Double, woundBonusTiles: Double): Boolean =
    distTiles <= DarkTemplarStaticStandoff.releaseTiles(gunRangeTiles, woundBonusTiles)

  /** Release edge past a gun's own reach, in tiles. */
  def releaseDistTiles(gunRangeTiles: Double, woundBonusTiles: Double): Double =
    DarkTemplarStaticStandoff.releaseTiles(gunRangeTiles, woundBonusTiles)

  /**
   * Escape past the release band on the away ray: walkable snapping can
   * shave a tile, so the leg lands one past the band instead of on it -
   * a settled escape projects onto itself instead of oscillating.
   */
  def escapeFrom(own: Pixel, gun: Pixel, release: Double): Pixel =
    own.project(gun, -(release + 1.0) * 32.0)

  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.DarkTemplar(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Protoss.DarkTemplar(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    Protoss.DarkTemplar(unit) && unit.canMove && ! unit.loaded

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    if (avoidGuns(unit)) return UnitControl.Claimed
    if (takeWorkers(unit)) return UnitControl.Claimed

    UnitControl.Declined
  }

  private val avoid = new Latch

  private def avoidGuns(unit: FriendlyUnitInfo): Boolean = {
    val gun = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.complete && e.unitClass.isStaticDefense && e.canAttack(unit)))(
      unit.pixelDistanceEdge(_))
    if (gun.isEmpty) { avoid(unit.id, fires = false, releases = true); return false }

    val g = gun.get
    val distTiles = unit.pixelDistanceEdge(g) * Maff.inv32
    // Clearly positive evaluation fights the gun instead: the shared
    // duel math, same inputs as the hunt, so the raid never disagrees
    // with the brain about a free cannon. Latched like the standoff:
    // entry is sharp, release only past the band, so the push cannot
    // re-grab the hull every other frame on the boundary.
    if (duelWorthIt(unit, g)) { avoid(unit.id, fires = false, releases = true); return false }

    // Gun-relative band (owner order): the gun's current reach plus
    // the edge hair plus the small wound term - same edge the
    // brain's standoff holds, one math for both legs.
    val wound = unit.woundPercentBonus(0.0, 0.3)
    val range = g.pixelRangeAgainst(unit) * Maff.inv32
    val release = releaseDistTiles(range, wound)
    if ( ! avoid(unit.id,
      fires = shouldAvoidCannon(distTiles, range, wound),
      releases = distTiles > release)) return false

    unit.agent.act("DarkTemplarStaticAvoid")
    val dest = escapeFrom(unit.pixel, g.pixel, release)
    unit.agent.forceTo(?(dest.walkable, dest, dest.walkablePixel))
    Commander.move(unit)

    true
  }

  private def duelWorthIt(unit: FriendlyUnitInfo, gun: UnitInfo): Boolean = {
    val pack = With.units.enemy.view.filter(c =>
      c.alive && gun.pixelDistanceEdge(c) * Maff.inv32 <= DarkTemplarBravery.packTiles).toSeq
    val ourDps = unit.unitClass.effectiveGroundDamage.toDouble / unit.unitClass.groundDamageCooldown.max(1) +
      unit.squad.toSeq.flatMap(_.units)
        .filter(u => u != unit && u.alive && u.unitClass.isWarrior && gun.pixelDistanceEdge(u) * Maff.inv32 <= DarkTemplarBravery.packTiles)
        .map(u => u.unitClass.effectiveGroundDamage.toDouble / u.unitClass.groundDamageCooldown.max(1)).sum
    val foeDps = ?(unit.effectivelyCloaked, 0.0, pack.map(f =>
      ?(f.unitClass.isStaticDefense && ! f.complete, 0.0, f.unitClass.effectiveGroundDamage.toDouble / f.unitClass.groundDamageCooldown.max(1))).sum)
    DarkTemplarBravery.shouldDuel(unit.totalHealth, ourDps, pack.map(_.totalHealth).sum, foeDps)
  }

  private def takeWorkers(unit: FriendlyUnitInfo): Boolean = {
    val workers = unit.matchups.targets.view.filter(t =>
      t.alive && t.visible && unit.canAttack(t) && t.unitClass.isWorker &&
        shouldTakeWorker(unit.pixelDistanceEdge(t) * Maff.inv32)).toSeq
    if (workers.isEmpty) return false

    NearestShot.take(unit, "HuntEnemyWorkers", workers)
  }
}
