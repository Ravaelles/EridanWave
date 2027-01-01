package Micro.Actions.Combat.Tactics

import org.scalatest.funsuite.AnyFunSuite

class ZealotKiteAwaySuite extends AnyFunSuite {

  test("a wounded cooling zealot steps off Zerg melee - always, no parity term (owner order 2026-12-30)") {
    // Steamhammer trace GAME_8000F733 unit 138: WalkToSlot ->
    // Chase -> Retreat -> Brawl flicker, killed one ling at
    // f6174, died f6190 never kiting. Third breakage of this
    // leg: (1) the parity count term (speedlings >= 3 AND
    // >= 2x friendly melee) almost never held in real
    // skirmishes, (2) thresholds wound>=4/cooldown>=8 narrowed
    // the window further, (3) the dispatch sat behind the Walk
    // leg so Walk frames never evaluated it. Owner order now:
    // cooldown >= 7 AND shieldWound > 0 against Zerg melee in
    // range steps off - numbers do not matter, the step-off
    // IS the trade cycle (swing, step, swing).
    def kite(isZealot: Boolean = true, shieldWound: Int = 1, cooldownLeft: Int = 7,
             zergMeleeInRange: Boolean = true): Boolean =
      ZealotKiteAway.zealotKiteAwayApplies(isZealot, shieldWound, cooldownLeft, zergMeleeInRange)
    assert(ZealotKiteAway.minShieldWound == 1)
    assert(ZealotKiteAway.minCooldownLeft == 7)
    assert(kite())
    assert(kite(shieldWound = 60, cooldownLeft = 24))
    // untouched shields or a nearly-ready swing: keep trading
    assert( ! kite(shieldWound = 0))
    assert( ! kite(cooldownLeft = 6))
    assert( ! kite(cooldownLeft = 0))
    // no Zerg melee in range: the leg never fires
    assert( ! kite(zergMeleeInRange = false))
    // scope: our zealots only
    assert( ! kite(isZealot = false))
  }
}
