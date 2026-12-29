package Micro.Actions.Combat.Tactics

import org.scalatest.funsuite.AnyFunSuite

class ZealotKiteAwaySuite extends AnyFunSuite {

  test("a wounded cooling zealot steps off zerglings instead of trading (owner order 2026-12-29)") {
    // Steamhammer PvZ trace GAME_D9280E88 f3925-4063: zealot #137
    // Push/FormUp into >=4 lings, Brawl-traded at f3969, Retreat
    // f4049, died f4063 - standing through its cooldown donated
    // the hits that killed it. Rule: shieldWound>=4 and
    // cooldownLeft>=8 -> KiteAway (step off while the blades are
    // down; the hub re-engages when the cycle is ready).
    def kite(isZealot: Boolean = true, shieldWound: Int = 4, cooldownLeft: Int = 8, hasLingThreat: Boolean = true): Boolean =
      ZealotKiteAway.zealotKiteAwayApplies(isZealot, shieldWound, cooldownLeft, hasLingThreat)
    assert(ZealotKiteAway.minShieldWound == 4)
    assert(ZealotKiteAway.minCooldownLeft == 8)
    // KNOWN DEFECT (review 2026-12-29, .ai/review.md ZealotKiteAway):
    // hasLingThreat is a boolean - one ling in 64px fires exactly
    // like the >=4-pack case, with no parity/count term contra
    // the doc's "parity still owns equal fights". The fix adds a
    // count term; this assertion then flips for the single-ling
    // parity case deliberately.
    assert(kite())
    assert(kite(shieldWound = 60, cooldownLeft = 24))
    // untouched shields or a ready swing: keep trading (Brawl owns
    // the frame - stepping off before any damage donates contact)
    assert( ! kite(shieldWound = 3))
    assert( ! kite(shieldWound = 0))
    assert( ! kite(cooldownLeft = 7))
    assert( ! kite(cooldownLeft = 0))
    // scope: our zealots vs zergling threats only
    assert( ! kite(isZealot = false))
    assert( ! kite(hasLingThreat = false))
  }
}
