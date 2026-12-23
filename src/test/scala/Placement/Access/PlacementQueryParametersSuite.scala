package Placement.Access

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

class PlacementQueryParametersSuite extends AnyFunSuite {

  test("choke keep-off applies to ordinary buildings") {
    assert(PlacementQueryParameters.farBanApplies(labelYes = Seq.empty, building = None))
    assert(PlacementQueryParameters.farBanApplies(labelYes = Seq(PlaceLabels.Supply), building = Some(Protoss.Pylon)))
  }

  test("wall-ins, town halls and gas dodge the choke keep-off") {
    // walls live on the choke by definition (label set by callers
    // after construction, so the exemption reads at accept time)
    assert( ! PlacementQueryParameters.farBanApplies(labelYes = Seq(PlaceLabels.Wall), building = None))
    assert( ! PlacementQueryParameters.farBanApplies(labelYes = Seq(PlaceLabels.TownHall), building = None))
    assert( ! PlacementQueryParameters.farBanApplies(labelYes = Seq.empty, building = Some(Protoss.Assimilator)))
  }
}
