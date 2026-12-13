package Micro.Actions.Combat.Decisioning.Combat.Close

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Protoss.Dragoon.DragoonCarrierHunt
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Micro.Actions.Combat.Decisioning.Combat.Shared.{CombatSituation}

/**
 * Dragoon carrier behavior: a Dragoon that would otherwise retreat shoots
 * a Carrier in range while its shields hold twenty, and closes a pathed
 * Carrier inside eleven tiles - to the hull with a ground path, else to
 * the halfway point with one. Steals only the retreat verdict, never the
 * fight - engaging guns keep their picks. Runs below the siege keep-off
 * and beside the Terran stand.
 */
object DragoonCarrierBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo, situation: CombatSituation): Boolean = {
    if ( ! Protoss.Dragoon(unit)) return false
    if ( ! situation.shouldRetreat) return false
    // Dying hulls keep their retreat: seventy hit points buy no Carrier
    // trade, only a donation - the interceptors do not miss.
    if ( ! DragoonCarrierHunt.healthyEnough(unit.totalHealth)) return false
    if (unit.shieldPoints < DragoonCarrierHunt.shieldFloor) return false

    val carrier = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.Carrier(e)))(
      unit.pixelDistanceEdge(_))
    if (carrier.isEmpty) return false

    if (unit.inRangeToAttack(carrier.get)) {
      unit.agent.act("DragoonCarrier")
      Commander.attack(unit, carrier.get)

      return true
    }

    val carrierTiles = unit.pixelDistanceEdge(carrier.get) * Maff.inv32
    // Pathed first, kernel vetoes: the hunt owns the no-path call, so
    // the leg never walks into a wall it already measured. Same
    // verdicts as the inline fallback below, one owner instead of two.
    val goal: Option[Pixel] =
      if (With.paths.groundPathExists(unit.tile, carrier.get.tile)) Some(carrier.get.pixel)
      else {
        val halfway = unit.pixel.midpoint(carrier.get.pixel)
        if (With.paths.groundPathExists(unit.tile, halfway.tile)) Some(halfway) else None
      }
    if ( ! DragoonCarrierHunt.shouldClose(isDragoon = true, unit.shieldPoints, carrierTiles, pathed = goal.isDefined)) return false

    unit.agent.act("DragoonCarrier")
    unit.agent.forceTo(goal.get)
    Commander.move(unit)

    true
  }
}
