package Micro.Actions.Protoss.Air

import Micro.Actions.UnitControl
import Debugging.Visualizations.Forces
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Decisioning.Kiting.CorsairSafety
import Micro.Actions.Combat.Maneuvering.{AirFlee, AirStaticStandoff}
import Micro.Agency.Commander
import Micro.Coordination.Pathing.MicroPathing
import Micro.Heuristics.Potential
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Corsair.{CorsairHuntKnownOverlords, CorsairRelocateWhenIdle}

object BeFlier extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits

  /** Flier steering: dodge Scourge toward friendly AA and nearby safety.
    * Transports have their own discipline (Transport -> BeShuttle); steering
    * them here too would give a Shuttle two movement owners in one frame. */
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.airborne && unit.canMove && ! unit.unitClass.isBuilding && ! unit.isTransport
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.airborne && unit.canMove && ! unit.unitClass.isBuilding && ! unit.isTransport
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean = unit.airborne && unit.canMove && ! unit.unitClass.isBuilding && ! unit.isTransport

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Scourge first, always (owner order): no other unit is
    // deadlier to a flyer - not even static guns - so the dodge
    // outranks the standoff below and fires two tiles early.
    val scourge = unit.matchups.threats
      .filter(Zerg.Scourge)
      .filter(_.pixelDistanceEdge(unit) < CorsairSafety.scourgeTriggerPixels(if (unit.canAttackAir) unit.pixelRangeAir else 0.0))
      .toVector

    if (scourge.nonEmpty) {

      // TODO: Sniping scourge that aren't facing us
      // TODO: Triangle juking of scourge

      unit.agent.forces(Forces.threat) = Potential.towardsUnit(unit, scourge.minBy(_.pixelDistanceEdge(unit)), -1)

      val safety = Maff.minBy(With.units.ours.view.filter(u => u.canAttackAir && ! u.flying))(_.pixelDistanceEdge(unit))
      safety.foreach(s => unit.agent.forces(Forces.regrouping) = Potential.towardsUnit(unit, s, 1))

      val waypoint = MicroPathing.getWaypointInDirection(unit, unit.agent.forces.sum.radians)
      if (waypoint.isDefined) {
        unit.agent.forceTo(waypoint)
        Commander.move(unit)
      }
    }
    // Static guns second: no flyer trades inside a gun building's
    // keep-off, and the jittered leg breaks shared-ray mills - but
    // never ahead of a Scourge dive.
    if (AirStaticStandoff.act(unit)) return UnitControl.claimedIf(! unit.ready)

    // Survival owns the frame: once a dodge above moved, the
    // ground leg below must not overwrite its destination with a
    // suppressed order.
    if (unit.unready) return UnitControl.claimedIf(! unit.ready)

    // Ground answers (owner order): marines, ghosts and hydras answer a
    // Corsair from fifteen tiles - the static leg above owns buildings,
    // the Scourge dodge above owns the instant kill, this owns the
    // rifles. Corsairs only: the sail cannot shoot the ground, so
    // parking inside its reach donates the hull for nothing.
    if (fleeGround(unit)) return UnitControl.claimedIf(! unit.ready)

    UnitControl.claimedIf(! unit.ready)
  }

  private def fleeGround(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Corsair(unit)) return false

    // Never abandon an uncovered Overlord (owner order): the hunt chain
    // owns kills inside eighteen tiles, so a flee that fires on every
    // firing position strands the kill while the guns watch - same
    // exemption as the squad brain's ten-tile flee, so the wider
    // fifteen-tile micro leg never vetoes what the hunt protects.
    if (CorsairHuntKnownOverlords.overlord(unit).exists(o =>
      CorsairRelocateWhenIdle.keepOverlord(o.tileDistanceCenter(unit.pixel)))) return false

    val threats = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && ! e.flying && e.unitClass.canAttack(unit)).map(_.pixel).toSeq
    AirFlee.fleePixel(
      unit.pixel,
      threats,
      unit.woundPercent(),
      With.mapPixelWidth,
      With.mapPixelHeight,
      AirFlee.marginLowTiles,
      AirFlee.marginHighTiles,
      AirFlee.groundTriggerTiles).exists(dest => {
      unit.agent.forceTo(dest)
      Commander.move(unit)
      true
    })
  }

}
