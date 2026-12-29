package Micro.Actions.Combat.Tactics

import org.scalatest.funsuite.AnyFunSuite

class ZealotKiteAwaySuite extends AnyFunSuite {

  test("a wounded cooling zealot steps off an outnumbering ling pack; parity keeps trading (owner order 2026-12-29)") {
    // Steamhammer PvZ trace GAME_D9280E88 f3925-4063: zealot #137
    // Brawl-traded into >=4 lings and died standing through its
    // cooldowns. The parity term is the shipped
    // zealotFallbackApplies count rule (review fix: the old
    // boolean hasLingThreat fired on a single ling contra the
    // parity stand order - characterized, now flipped).
    def kite(isZealot: Boolean = true, shieldWound: Int = 4, cooldownLeft: Int = 8,
             speedlingsInRange: Int = 4, friendlyMelee: Int = 1): Boolean =
      ZealotKiteAway.zealotKiteAwayApplies(isZealot, shieldWound, cooldownLeft, speedlingsInRange, friendlyMelee)
    assert(ZealotKiteAway.minShieldWound == 4)
    assert(ZealotKiteAway.minCooldownLeft == 8)
    assert(kite())
    assert(kite(shieldWound = 60, cooldownLeft = 24))
    assert(kite(speedlingsInRange = 3, friendlyMelee = 1))
    assert(kite(speedlingsInRange = 4, friendlyMelee = 2))
    // parity / single-ling: stand and trade (2v3 upgraded-ling precedent)
    assert( ! kite(speedlingsInRange = 1))
    assert( ! kite(speedlingsInRange = 3, friendlyMelee = 2))
    assert( ! kite(speedlingsInRange = 2, friendlyMelee = 1))
    // untouched shields or a ready swing: keep trading
    assert( ! kite(shieldWound = 3))
    assert( ! kite(shieldWound = 0))
    assert( ! kite(cooldownLeft = 7))
    assert( ! kite(cooldownLeft = 0))
    // scope: our zealots only
    assert( ! kite(isZealot = false))
  }
}
