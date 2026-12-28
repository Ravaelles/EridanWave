package ProxyBwapi.UnitTracking

import Utilities.Time.Forever
import org.scalatest.funsuite.AnyFunSuite

class ImaginationSuite extends AnyFunSuite {

  test("an unseen warrior never expires by age alone (owner order 2026-12-28, PurpleWave 999 trace)") {
    // Reproduction: foe warriors last seen minutes ago used to be
    // pronounced Dead at the eight-minute survival assumption,
    // dropping out of the remembered skim pool - the foe skim
    // collapsed and ArmyStrength pinned 999 once the decayed peak
    // crossed the floor. Time in fog must not erase a scouted
    // army: only timed removals and irradiate clocks expire.
    assert(Imagination.survivalExpiryFrames(timedRemovalFrames = 100, irradiSurvivalFrames = -1) == 100)
    assert(Imagination.survivalExpiryFrames(timedRemovalFrames = -1, irradiSurvivalFrames = 250) == 250)
    // timed effects win over the irradiate clock when both apply
    assert(Imagination.survivalExpiryFrames(timedRemovalFrames = 100, irradiSurvivalFrames = 250) == 100)
    // neither applies (every ordinary warrior): Forever - the
    // Dead-by-age branch can never fire for them
    assert(Imagination.survivalExpiryFrames(timedRemovalFrames = -1, irradiSurvivalFrames = -1) == Forever())
  }
}
