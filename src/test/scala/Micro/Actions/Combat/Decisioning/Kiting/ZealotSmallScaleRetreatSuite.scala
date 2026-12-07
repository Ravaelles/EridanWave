package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class ZealotSmallScaleRetreatSuite extends AnyFunSuite {

  test("a mobbed zealot in a Protoss grind steps off, a duelist never does (4+3Zeal)") {
    // Owner order: 2+ live foes on one blade is a regroup - the line
    // trades the next grind two-on-one instead of donating one-on-two.
    assert(ZealotSmallScaleRetreat.mobbedFoes == 2)
    assert(ZealotSmallScaleRetreat.retreatCooldownFrames == 12)
    assert(ZealotSmallScaleRetreat.shouldRetreat(
      isZealot = true, foeProtoss = true, mobbedFoes = 2, cooldownLeft = 13))
    assert(ZealotSmallScaleRetreat.shouldRetreat(
      isZealot = true, foeProtoss = true, mobbedFoes = 5, cooldownLeft = 30))
    assert( ! ZealotSmallScaleRetreat.shouldRetreat(
      isZealot = true, foeProtoss = true, mobbedFoes = 1, cooldownLeft = 30))
    assert( ! ZealotSmallScaleRetreat.shouldRetreat(
      isZealot = true, foeProtoss = true, mobbedFoes = 4, cooldownLeft = 12))
    assert( ! ZealotSmallScaleRetreat.shouldRetreat(
      isZealot = true, foeProtoss = true, mobbedFoes = 4, cooldownLeft = 0))
    // Blades only, Protoss grinds only: dragoon lines and Zerg surrounds
    // keep today's legs.
    assert( ! ZealotSmallScaleRetreat.shouldRetreat(
      isZealot = false, foeProtoss = true, mobbedFoes = 4, cooldownLeft = 30))
    assert( ! ZealotSmallScaleRetreat.shouldRetreat(
      isZealot = true, foeProtoss = false, mobbedFoes = 4, cooldownLeft = 30))
    // A duelist shoots: loaded guns spend, never retreat.
    assert( ! ZealotSmallScaleRetreat.shouldRetreat(
      isZealot = true, foeProtoss = true, mobbedFoes = 4, cooldownLeft = 12))
  }
}
