package Gameplans.All

import Lifecycle.With
import Macro.Actions.{EmergencyCannonExtender, MacroActions, RequireEssentials}
import Planning.Plans.Plan
import ProxyBwapi.Races.Protoss

abstract class GameplanImperative extends Plan with Modal with MacroActions  {
  def activated: Boolean = true
  def completed: Boolean = false
  final def isComplete: Boolean = completed || ! activated

  var doBasics      : Boolean = true
  var doBuildOrder  : Boolean = true
  var doAutosupply  : Boolean = true

  def doWorkers(): Unit = {
    if ( ! With.self.isZerg) {
      pumpWorkers(maximumConcurrently = 2, oversaturate = false)
    }
  }

  override def onUpdate(): Unit = {
    if ( ! activated) return
    if (isComplete) return
    status(toString)
    if (doBasics) {
      RequireEssentials()
    }
    if (doBuildOrder) {
      executeBuild()
    }
    if (doAutosupply) {
      autosupply()
    }
    if (doBasics) {
      doWorkers()
      ensureBaseDefenseMinimums()
      expandWhenBanked()
      bankFloor()
      EmergencyCannonExtender.run()
    }
    executeMain()
  }

  /** Bank-floor production (owner order 2026-12-24): past 600
    * banked minerals the gateways never idle - zealots always
    * flow, dragoons too once gas banks past 200 (dragoon pump
    * first: preferred, drifting toward 50/50). Emitted before
    * executeMain so floor requests insert ahead of plan tech
    * pumps in the sim: expensive carrier/reaver requests
    * scheduled first otherwise reserve the whole projection and
    * starve ground production behind StealsMinerals denials
    * while the real bank sits idle (MadMixT incident, MacroSim
    * denial census in the trace log). Protoss only; other races
    * keep their plans' own fueling. UMS-exempt like expandWhenBanked
    * (review fix): no macro economy is an absent input there, so a
    * banked UMS resource pool must not spam gateway pumps. */
  def bankFloor(): Unit = {
    if ( ! With.self.isProtoss) return
    if (With.umsMode) return

    if (bankFloorDragoons(minerals, gas)) pump(Protoss.Dragoon)
    if (bankFloorZealots(minerals)) pump(Protoss.Zealot)
  }

  def executeBuild(): Unit = {}

  def executeMain(): Unit
}