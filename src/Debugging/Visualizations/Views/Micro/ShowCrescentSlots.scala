package Debugging.Visualizations.Views.Micro

import Debugging.Visualizations.Rendering.DrawMap
import Debugging.Visualizations.Views.DebugView
import Lifecycle.With
import Micro.Actions.Combat.Decisioning.Combat.Dress.ApproachEnemyFormation
import bwapi.Color

/**
 * Crescent slots (owner order): every warrior's formation slot, drawn
 * as a small circle with a line to its hull - white where the duel's
 * Formation owns the frame, gray everywhere else. White reads as the
 * order ("stand here"); gray reads as the comparison ("here is where
 * the line would put you"). UMS maps only: ladder never plays UMS, so
 * the UMS gate is the tournament gate - no tournament game ever pays
 * for or leaks a pixel of this.
 */
object ShowCrescentSlots extends DebugView {

  /** Slot ring radius, in pixels: small enough to read as a spot. */
  val slotRingPixels: Int = 10

  /** Formation-owned frame (pure flags): the duel's Formation (or the
    * Dress that sequences it) owns the hull - every other chain only
    * compares against the slot. */
  def formationOwns(lastAction: Option[String]): Boolean =
    lastAction.exists(a => a == "Formation" || a == "Dress")

  override def renderMap(): Unit = {
    if ( ! With.umsMode) return

    With.units.ours.view.filter(u =>
      u.alive && u.unitClass.isWarrior && ! u.flying).foreach(unit => {
      ApproachEnemyFormation.crescentSlotFor(unit).foreach(slot => {
        val active = formationOwns(unit.agent.lastAction)
        val color: Color = if (active) Color.White else Color.Grey
        DrawMap.line(unit.pixel, slot, color)
        DrawMap.circle(slot, slotRingPixels, color)
      })
    })
  }
}
