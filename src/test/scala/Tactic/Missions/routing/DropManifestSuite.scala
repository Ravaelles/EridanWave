package Tactic.Missions.routing

import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit

class DropManifestSuite extends AnyFunSuite {

  private def unit(unitType: UnitType, id: Int): FriendlyUnitInfo =
    TestKit.friendly(unitType, id, 0, 0)

  test("a Reaver-loaded ride fetches only its required manifest mate") {
    // Owner order: other units never divert the pair - but the missing
    // mate still boards, or Evacuation waits forever for a hull it
    // refuses to fetch while the hull waits for a boarding order.
    TestKit.seedWorld()
    val mate = unit(UnitType.Protoss_Reaver, 1)
    val templar = unit(UnitType.Protoss_High_Templar, 2)
    assert(DropManifest.fetchableManifest(hasReaverAboard = true, required = Seq(mate), candidates = Seq(mate, templar)) == Seq(mate))
    assert(DropManifest.fetchableManifest(hasReaverAboard = true, required = Seq.empty, candidates = Seq(templar)).isEmpty)
    assert(DropManifest.fetchableManifest(hasReaverAboard = false, required = Seq(mate), candidates = Seq(mate, templar)) == Seq(mate, templar))
    assert(DropManifest.fetchableManifest(hasReaverAboard = false, required = Seq.empty, candidates = Seq.empty).isEmpty)
  }
}
