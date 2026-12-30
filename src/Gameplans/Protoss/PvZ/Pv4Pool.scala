package Gameplans.Protoss.PvZ

import Lifecycle.With
import Macro.Actions.MacroActions
import Placement.Access.PlacementQuery
import ProxyBwapi.Races.Protoss
import Utilities.UnitFilters.IsWarrior

object Pv4Pool extends MacroActions {

  def apply(): Unit = {
    if (With.fingerprints.fourPool() && unitsEverComplete(IsWarrior) < 9) {
      once(8, Protoss.Probe)
      once(Protoss.Pylon)
      once(9, Protoss.Probe)
      if (have(Protoss.Forge)) {
        // Desired-total cap (review fix B2) + spacing anchors at
        // main (review fix): base-scoped query so the clamp set
        // matches the sim diff set and siblings keep spacing.
        val cannonQuery = cannonSpacingAnchors(
          new PlacementQuery(Protoss.PhotonCannon).requireBase(With.geography.ourMain),
          With.geography.ourMain)
        get(cannonQuantityForQuery(3, Protoss.PhotonCannon, cannonQuery), Protoss.PhotonCannon, cannonQuery)
      }
      once(Protoss.Gateway)
      autosupply()
      pumpWorkers()
      pump(Protoss.Zealot)
      cancel(Protoss.Assimilator, Protoss.CyberneticsCore, Protoss.Nexus)
      get(2, Protoss.Gateway)
    }
  }
}
