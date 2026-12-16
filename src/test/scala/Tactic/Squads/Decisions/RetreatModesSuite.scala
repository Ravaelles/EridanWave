package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class RetreatModesSuite extends AnyFunSuite {

  test("slow precious aboard withdraws cautious, nobody precious runs fast") {
    // Owner order: Reaver or High Templar aboard sets the chain's
    // pace - the anchors wait, staged. No slow precious hull and
    // the whole cluster runs the full chain home at once.
    assert(RetreatModes.decide(hasSlowPrecious = true) == RetreatModes.Cautious)
    assert(RetreatModes.decide(hasSlowPrecious = false) == RetreatModes.Fast)
  }
}
