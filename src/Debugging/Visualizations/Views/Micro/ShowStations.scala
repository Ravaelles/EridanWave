package Debugging.Visualizations.Views.Micro

import Debugging.Visualizations.Rendering.DrawMap
import Debugging.Visualizations.Views.DebugView
import Lifecycle.With
import bwapi.Color

/**
 * Formation stations (owner order, adapted from the old branch's
 * ShowCrescentSlots): every warrior's assigned slot drawn as a grey
 * circle with a line to its hull - "stand here". Unlike the old
 * branch there is no white/grey ownership split here: station pull
 * is one continuous force among many, so the slot is always simply
 * drawn grey, never as a binary order. Local visible runs only:
 * the view draws exclusively under ERIDANWAVE_VISIBLE (wine-run
 * sets ERIDANWAVE_HEADLESS=0 for --visible); headless, batch and
 * tournament runs never pay for or leak a pixel of it.
 */
object ShowStations extends DebugView {

  /** Slot ring radius, in pixels: small enough to read as a spot. */
  val slotRingPixels: Int = 10

  /** Draw predicate (pure): own ground warriors with a defined
    * station, in a local visible run. */
  def shouldDrawStation(isWarrior: Boolean, flying: Boolean, hasStation: Boolean, visibleLocal: Boolean): Boolean =
    isWarrior && ! flying && hasStation && visibleLocal

  def visibleLocal: Boolean = sys.env.get("ERIDANWAVE_HEADLESS").contains("0")

  override def renderMap(): Unit = {
    val local = visibleLocal
    if ( ! local) return

    With.units.ours.view.foreach(unit => {
      val slot = unit.agent.station.pixel
      if (shouldDrawStation(
          isWarrior     = unit.alive && unit.unitClass.isWarrior,
          flying        = unit.flying,
          hasStation    = slot.isDefined,
          visibleLocal  = local)) {
        DrawMap.line(unit.pixel, slot.get, Color.Grey)
        DrawMap.circle(slot.get, slotRingPixels, Color.Grey)
      }
    })
  }
}
