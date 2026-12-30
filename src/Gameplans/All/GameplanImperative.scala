package Gameplans.All

import Lifecycle.With
import Macro.Actions.{EmergencyCannonExtender, LurkerCannonDefense, MacroActions, RequireEssentials}
import Planning.Plans.Plan
import ProxyBwapi.Races.{Protoss, Zerg}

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
      ensureObservatory()
      EmergencyCannonExtender.run()
      LurkerCannonDefense.run()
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

  private var observatoryFloorLogged: Boolean = false

  /** Observatory floor (owner order 2026-12-28, Steamhammer trace:
    * lurkers shown at 150+ supply for 17 minutes and not one
    * Observatory was ever started - the plan's own
    * get(Observatory) starved behind army/tech pumps in the sim
    * for the whole game): past 100 supply with a known cloaked
    * threat (lurkers likely, or enemy Dark Templars shown), the
    * Robotics->Observatory requests insert ahead of executeMain
    * like bankFloor, and Observers pump once it completes.
    * Destruction re-arms the floor (have, not haveEver).
    * Protoss macro only, UMS-exempt like bankFloor. */
  def ensureObservatory(): Unit = {
    if ( ! With.self.isProtoss) return
    if (With.umsMode) return

    // Lurker-capable infrastructure arms the floor too (owner
    // order 2026-12-30, GAME_16CD9B72: egg seen f12542, first
    // Observer f15408 - two blind minutes): a shown Lair +
    // Hydralisk Den can field lurkers whether or not one was
    // ever seen, so capability counts as the cloaked threat.
    val cloakedThreat = enemyLurkersLikely || enemyHasShown(Protoss.DarkTemplar) ||
      lurkerCapableThreat(enemyHasShown(Zerg.Lair), enemyHasShown(Zerg.HydraliskDen))
    if ( ! observatoryDue(supplyUsed200, cloakedThreat, have(Protoss.Observatory))) return

    if ( ! observatoryFloorLogged) {
      observatoryFloorLogged = true
      Debugging.CherryVis.CherryVis.logStrategic(
        f"Observatory floor armed: Robotics+Observatory requested (cloaked threat, supply $supplyUsed200)")
    }
    get(Protoss.RoboticsFacility, Protoss.Observatory)
    if (haveComplete(Protoss.Observatory)) pump(Protoss.Observer, 2)
  }

  def executeBuild(): Unit = {}

  def executeMain(): Unit
}