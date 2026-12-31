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
    assert(FormationExempt.formationExemptApplies(isDarkTemplar = true, onlyVulturesNearby = false, noFormations = false))
    assert(FormationExempt.formationExemptApplies(isDarkTemplar = false, onlyVulturesNearby = true, noFormations = false))
    assert(FormationExempt.formationExemptApplies(isDarkTemplar = true, onlyVulturesNearby = true, noFormations = false))
    assert( ! FormationExempt.formationExemptApplies(isDarkTemplar = false, onlyVulturesNearby = false, noFormations = false))
    assert(FormationExempt.formationExemptApplies(isDarkTemplar = false, onlyVulturesNearby = false, noFormations = true))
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
}
