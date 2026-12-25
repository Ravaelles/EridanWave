package Tactic.Tactics.Scouting.Monitor

import org.scalatest.funsuite.AnyFunSuite

class RevealExpansionBlockedSuite extends AnyFunSuite {

  test("a blocker counts only inside four tiles of the site") {
    assert(RevealExpansionBlockedWithHiddenUnit.blockerTiles == 4.0)
    assert(RevealExpansionBlockedWithHiddenUnit.siteBlocked(0.0))
    assert(RevealExpansionBlockedWithHiddenUnit.siteBlocked(3.99))
    assert(!RevealExpansionBlockedWithHiddenUnit.siteBlocked(4.0))
    assert(!RevealExpansionBlockedWithHiddenUnit.siteBlocked(12.0))
  }

  test("a lurker threatens main only inside fifty tiles") {
    assert(RevealExpansionBlockedWithHiddenUnit.lurkerNearMainTiles == 50.0)
    assert(RevealExpansionBlockedWithHiddenUnit.lurkerThreatensMain(0.0))
    assert(RevealExpansionBlockedWithHiddenUnit.lurkerThreatensMain(49.99))
    assert(!RevealExpansionBlockedWithHiddenUnit.lurkerThreatensMain(50.0))
    assert(!RevealExpansionBlockedWithHiddenUnit.lurkerThreatensMain(120.0))
  }
}
