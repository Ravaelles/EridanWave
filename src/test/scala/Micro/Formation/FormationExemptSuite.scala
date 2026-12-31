package Micro.Formation

import org.scalatest.funsuite.AnyFunSuite

class FormationExemptSuite extends AnyFunSuite {

  test("one home owns every formation exemption (owner order 2026-12-30)") {
    // Dark Templars never read a formation placement; a ground
    // warrior staring down only Vultures inside thirteen tiles
    // at eval 0.4+ skips dressing too. New exempt kinds join
    // HERE - every consumer (slots, walk naming, yields,
    // retreat legs) reads this one verdict instead of growing
    // per-leg unit checks.
    assert(FormationExempt.formationExemptApplies(isDarkTemplar = true, onlyVulturesNearby = false))
    assert(FormationExempt.formationExemptApplies(isDarkTemplar = false, onlyVulturesNearby = true))
    assert(FormationExempt.formationExemptApplies(isDarkTemplar = true, onlyVulturesNearby = true))
    assert( ! FormationExempt.formationExemptApplies(isDarkTemplar = false, onlyVulturesNearby = false))
  }

  test("brain-owned exemption is narrower: only driver-owned hulls skip the generic retreat legs") {
    // The vulture-only dragoon is formation-exempt but still a
    // generic Combat hull - its retreats stay Combat's. The
    // Dark Templar's own brain (evade legs, cannon ring) owns
    // its survival movement, so the generic Retreat/WalkYield/
    // Stealth legs stand down for it alone today. Future
    // driver-owned kinds (observer/shuttle today run their
    // drivers ahead of Combat) join this verdict when their
    // driver pre-empts Combat the same way.
    assert(FormationExempt.brainOwnedApplies(isDarkTemplar = true))
    assert( ! FormationExempt.brainOwnedApplies(isDarkTemplar = false))
  }

  test("past fifteen hundred banked minerals nobody dresses (owner order 2026-12-31)") {
    // Formations, WalkToSlot naming and the pack rally all
    // stand down army-wide while the bank holds over the
    // line: the march goes straight at the terminus.
    def rich(minerals: Int = 1501): Boolean =
      FormationExempt.richMineralBanApplies(minerals)
    assert(FormationExempt.formationBanMinMinerals == 1500)
    assert(rich())
    assert(rich(minerals = 5000))
    assert( ! rich(minerals = 1500))
    assert( ! rich(minerals = 1499))
    assert( ! rich(minerals = 0))
  }
}
