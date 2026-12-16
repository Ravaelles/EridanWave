package Micro.Actions

import org.scalatest.funsuite.AnyFunSuite

class UnitDecisionSuite extends AnyFunSuite {

  test("every decision key is stable and unique") {
    // Keys feed the behavior chains: renaming one silently
    // rewrites forensic history, so the vocabulary is pinned.
    val keys = Seq(
      UnitDecision.Survive, UnitDecision.Retreat, UnitDecision.Rally,
      UnitDecision.Rejoin, UnitDecision.Shoot, UnitDecision.HoldFire,
      UnitDecision.KiteAway, UnitDecision.Attack, UnitDecision.Push,
      UnitDecision.Dress, UnitDecision.March).map(_.key)
    assert(keys == Seq(
      "Survive", "Retreat", "Rally", "Rejoin", "Shoot", "HoldFire",
      "KiteAway", "Attack", "Push", "Dress", "March"))
    assert(keys.distinct.size == keys.size)
  }

  test("a typed claim carries its decision, a legacy claim carries none") {
    assert(UnitControl.claimedIf(ownsFrame = true, UnitDecision.KiteAway).decisionKind == Some(UnitDecision.KiteAway))
    assert( ! UnitControl.claimedIf(ownsFrame = false, UnitDecision.KiteAway).claimed)
    assert(UnitControl.Claimed.decisionKind.isEmpty)
    assert(UnitControl.Decided(UnitDecision.Push).claimed)
    assert(UnitControl.decided(UnitDecision.Push).decisionKind == Some(UnitDecision.Push))
  }
}
