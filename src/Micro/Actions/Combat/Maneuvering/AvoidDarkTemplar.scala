package Micro.Actions.Combat.Maneuvering

import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Cloaked-Templar dodge (thin child of the shared back): a remembered
 * Dark Templar that cannot be seen kills in two swipes, so the line
 * steps around the memory instead of rallying or engaging through it.
 * Visible Templar are fought, not fled.
 */
object AvoidDarkTemplar {

  /** The blade kills at melee; the dodge starts one step outside that. */
  val avoidTiles: Double = 4.0

  /**
   * Workers give the blade extra room: they cannot answer back, so the
   * dodge starts wider instead of trading a probe for a late step out.
   */
  val workerAvoidTiles: Double = 5.5

  def avoidTilesFor(isWorker: Boolean): Double =
    if (isWorker) workerAvoidTiles else avoidTiles

  /**
   * Dragoon berth vs unseen blades (owner order, Goon_v_DT): the
   * observer arrives late, so dragoons outlive the wait by fleeing -
   * always, wounded or whole. A blade showing its back walks away, so
   * two tiles suffice; a blade facing the hull owns the band 3.2 plus
   * the wound bonus (whole 3.2, fully bleeding 4.7).
   */
  val backShownTiles: Double = 2.0
  val dragoonBaseTiles: Double = 3.2

  def avoidTilesDragoon(showingBack: Boolean, woundBonusTiles: Double): Double =
    if (showingBack) backShownTiles else dragoonBaseTiles + woundBonusTiles

  /** Escape stride, in tiles: straight out, no pathing detours. */
  val fleeTiles: Double = 10.0

  def act(unit: FriendlyUnitInfo): Boolean =
    if (Protoss.Dragoon(unit)) actDragoon(unit)
    else AvoidUnseenKillers.avoid(unit, Protoss.DarkTemplar(_), avoidTilesFor(unit.unitClass.isWorker), fleeTiles, "AvoidDarkTemplar")

  private def actDragoon(unit: FriendlyUnitInfo): Boolean =
    AvoidUnseenKillers.nearestKiller(unit, Protoss.DarkTemplar(_)).exists(killer =>
      AvoidUnseenKillers.fleeFrom(
        unit,
        killer,
        avoidTilesDragoon(killer.showingBackTo(unit), unit.woundPercentBonus(0.0, 1.5)),
        fleeTiles,
        "AvoidDarkTemplar"))
}
