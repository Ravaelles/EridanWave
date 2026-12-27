package Micro.Actions.Combat.Maneuvering

import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Burrowed-Lurker dodge (thin child of the shared back): a remembered
 * Lurker that cannot be seen cannot be shot, and its spines outrange
 * every ground duel - so the line steps around the memory instead of
 * rallying or engaging through it. Visible Lurkers are fought, not fled.
 * Wired at the top of Fight.perform: claims the frame only inside its
 * band (act returns false otherwise), never a standing override.
 */
object AvoidLurkers {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior &&
      AvoidUnseenKillers.nearestKiller(unit, Zerg.Lurker(_)).exists(killer =>
        unit.tileDistanceEdge(killer) < avoidTilesFor(Protoss.Reaver(unit), unit.scarabs))

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Lurker spines reach six tiles; the dodge starts three and a
    * half outside that (owner order 2026-12-27: +1.5 over the old
    * 8.0 - units kept stepping out of the band, re-entering spine
    * range on the march back, and dying in the cycle). */
  val avoidTiles: Double = 9.5

  /**
   * Scarab-loaded Reavers close to this instead of dodging: spines stop
   * at six tiles and the Reaver outranges them, so a hull with ammunition
   * walks to firing distance instead of milling outside. Below one
   * scarab the full dodge stands - an empty hull trades for nothing.
   */
  val reaverAvoidTiles: Double = 7.05

  def avoidTilesFor(isReaver: Boolean, scarabs: Int): Double =
    if (isReaver && scarabs > 0) reaverAvoidTiles else avoidTiles

  /** Escape stride, in tiles: straight out, no pathing detours. */
  val fleeTiles: Double = 10.0

  def act(unit: FriendlyUnitInfo): Boolean =
    AvoidUnseenKillers.avoid(
      unit,
      Zerg.Lurker(_),
      avoidTilesFor(Protoss.Reaver(unit), unit.scarabs),
      fleeTiles,
      "AvoidLurkers")
}
