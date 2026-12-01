package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.{Maff, WoundMargin}
import Mathematics.Points.Pixel
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.{CanBeatTanksDefence, CanBreakThroughTanks, TankVerdict}
import Utilities.Latch

/**
 * Artillery keep-off, one rule near the top of every retreat plan (no
 * game in the kernel): a detected ground unit of any class that is not
 * under a forced battle order never closes inside 13.2 tiles of one,
 * plus up to 2 wound tiles - a dying hull turns at fifteen, a fresh one
 * at thirteen. Siege range is twelve, so the band always clears the
 * shells with 1.2 to spare for the frame the spotter blinks. The fallback
 * steps one tile past the line along the ray, recomputed every frame, so
 * the line holds instead of milling. Only an explicit forced fight
 * overrules it: a committed attack verdict, a mission commit, or yolo -
 * everything else yields. The duel never overrules it either: Close
 * stands down inside an unbeaten band through the same check, so the
 * charge never walks into what the keep-off just left.
 * The gun set is one predicate: sieged tanks today, the next long gun
 * tomorrow.
 */
object ArtilleryKeepOff extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.canMove

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.canMove && nearestShell(unit).exists(gun =>
      shouldYield(unit.pixelDistanceEdge(gun) * Maff.inv32, unit.woundPercent()))

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** The long guns this rule answers to, one place to grow. */
  def isArtillery(enemy: UnitInfo): Boolean = Terran.SiegeTankSieged(enemy)

  /** Keep-off of a fresh hull, in tiles: gun range plus a blink margin. */
  val baseKeepOffTiles: Double = 13.2

  /** Extra keep-off of a fully wounded hull, in tiles. */
  val woundBonusTiles: Double = 2.0

  /** Step past the line, in tiles: the fallback lands outside, not on it. */
  val pastLineTiles: Double = 1.0

  /**
   * Release margin past the line, in tiles: the yield holds a tile past
   * entry before the duel may walk back in, or the boundary trades the
   * hull every frame it breathes across it.
   */
  val releaseMarginTiles: Double = 1.0

  def keepOffTiles(wound01: Double): Double =
    baseKeepOffTiles + WoundMargin(0.0, woundBonusTiles).tiles(wound01)

  def shouldYield(distTiles: Double, wound01: Double): Boolean =
    distTiles < keepOffTiles(wound01)

  def released(distTiles: Double, wound01: Double): Boolean =
    distTiles > keepOffTiles(wound01) + releaseMarginTiles

  private val yielding = new Latch

  def yieldLatched(unitId: Int, distTiles: Double, wound01: Double): Boolean =
    yielding(
      unitId,
      fires    = shouldYield(distTiles, wound01),
      releases = released(distTiles, wound01),
      initial  = shouldYield(distTiles, wound01))

  def fallback(own: Pixel, threat: Pixel, keepOffTiles: Double): Pixel =
    own.project(threat, -(keepOffTiles + pastLineTiles) * 32.0)

  /**
   * Nearest live sieged gun, in tiles: one scan for the keep-off, the
   * duel gate and the push legs. Same filters the keep-off always ran,
   * so behavior is identical by construction.
   */
  def nearestShell(unit: FriendlyUnitInfo): Option[UnitInfo] =
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && isArtillery(e)))(
      unit.pixelDistanceEdge(_))

  def nearestShellTiles(unit: FriendlyUnitInfo): Double =
    nearestShell(unit).map(gun => unit.pixelDistanceEdge(gun) * Maff.inv32).getOrElse(Double.PositiveInfinity)

  /**
   * Duel veto (seam over the shared check): inside an unbeaten shell
   * band the duel does not charge - the keep-off owns those feet, so
   * Close stands down instead of walking in and bouncing every other
   * frame. Beaten guns (forced fight or a maxed army) duel as before.
   */
  def unbeatenShells(unit: FriendlyUnitInfo): Boolean = {
    val distTiles = nearestShellTiles(unit)
    val (breakDragoons, breakTanks) = CanBreakThroughTanks.counts()
    distTiles <= keepOffTiles(unit.woundPercent()) &&
      ! CanBeatTanksDefence.check(
        With.self.supplyUsed200,
        CanBeatTanksDefence.forcedToFightUnit(unit),
        distTiles,
        breakDragoons,
        breakTanks,
        CanBreakThroughTanks.assaultsLocally(unit))
  }

  def act(unit: FriendlyUnitInfo): Boolean = {
    if (unit.flying) return false
    if ( ! unit.canMove) return false
    // Only an explicit battle order overrules the shells: a committed
    // attack verdict, a mission commit, or yolo. Everything else yields.
    if (CanBeatTanksDefence.forcedToFightUnit(unit)) return false

    nearestShell(unit).exists(gun => {
      val distTiles = unit.pixelDistanceEdge(gun) * Maff.inv32
      val (breakDragoons, breakTanks) = CanBreakThroughTanks.counts()
      if (CanBeatTanksDefence.check(With.self.supplyUsed200, forcedFight = false, distTiles, breakDragoons, breakTanks, CanBreakThroughTanks.assaultsLocally(unit))) false
      else if ( ! yieldLatched(unit.id, distTiles, unit.woundPercent())) false
      else {
        val keepOff = keepOffTiles(unit.woundPercent())
        unit.cherryVisUnitLog("ArtilleryKeepOff")
        val dest = CornerAntiStuckGuard.guard(
          fallback(unit.pixel, gun.pixel, keepOff),
          With.mapPixelWidth,
          With.mapPixelHeight)
        unit.agent.forceTo(dest)
        Commander.move(unit)
        true
      }
    })
  }
}
