package Macro.Actions

import Lifecycle.With
import Macro.Facts.MacroFacts
import Macro.Requests.RequestUnit
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import Utilities.?

object Pump {
  def apply(
      unitClass           : UnitClass,
      maximumTotal        : Int = 400,
      maximumConcurrently : Int = 400): Unit = {

    val builderClass: UnitClass = unitClass.whatBuilds._1

    val canBuild: Boolean = (
      unitClass.buildTechEnabling.forall(MacroFacts.techStarted)
        && unitClass.buildUnitsEnabling.forall(With.units.existsOurs(_))
        && unitClass.buildUnitsBorrowed.forall(With.units.existsOurs(_)))

    if ( ! canBuild) return

    // Mutalisk zealot-stop at the single pump choke (review fix
    // M13: MacroActions.pumpRatio -> PumpRatio -> Pump bypassed the
    // wrapper guard entirely). One-off get/once requests are not
    // pumps and keep their immediate semantics.
    if (MacroFacts.stopsZealotProduction(
      unitClass == Protoss.Zealot, MacroFacts.liveEnemies(Zerg.Mutalisk), With.self.gas)) return

    // Observer cap (owner order 2026-12-30, BetaStar game built
    // two Observers early on a false DT suspicion): with no
    // shown invisible threat below 120 supply, at most one
    // Observer however many were requested. Kernel in
    // MacroCounting (single choke for pump/pumpRatio alike).
    // Carrier ratio + lifetime worker caps (owner orders
    // 2026-12-31) ride the same choke - see
    // MacroCounting.productionCappedQuantity.
    val cappedMaximumTotal =
      if (unitClass == Protoss.Observer)
        MacroFacts.observerPumpCapMaximum(
          With.self.supplyUsed200, MacroFacts.enemyShownCloakedThreat, maximumTotal,
          enemyIsProtoss = With.enemies.exists(_.isProtoss),
          enemyDarkTemplarCount = With.units.enemy.count(e =>
            e.alive && e.likelyStillThere && Protoss.DarkTemplar(e)))
      else MacroFacts.productionCappedQuantity(unitClass, maximumTotal)

    lazy val builders = With.macroCounts.oursExtant(builderClass)
    lazy val hatches  = With.macroCounts.oursExtant(Zerg.Hatchery)
    lazy val capacity = ?(builderClass == Zerg.Larva, hatches * unitClass.copiesProduced, builders)
    val unitsComplete = With.macroCounts.oursComplete(unitClass)
    val wavesAhead    = 4

    if (maximumConcurrently < 400) {
      var maxQuantity = 0
      (0 until wavesAhead).foreach(wave => {
        val quantity = Math.min(
          cappedMaximumTotal,
          unitsComplete + maximumConcurrently * (1 + wave))
        if (quantity > maxQuantity) {
          With.scheduler.request(
            this,
            RequestUnit(
              unitClass,
              quantity,
              ?(wave > 0, With.frame + unitClass.buildFrames * wave, 0)))
        }
        maxQuantity = Math.max(maxQuantity, quantity)
      })
    } else {
      With.scheduler.request(
        this,
        RequestUnit(
          unitClass,
          Math.min(
            cappedMaximumTotal,
            unitsComplete + capacity * wavesAhead)))
    }
  }
}
