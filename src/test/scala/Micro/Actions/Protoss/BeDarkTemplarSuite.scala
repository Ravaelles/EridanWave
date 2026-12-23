package Micro.Actions.Protoss

import org.scalatest.funsuite.AnyFunSuite

class BeDarkTemplarSuite extends AnyFunSuite {

  test("engagement opens at the 7.5-tile static floor") {
    // Owner order: cannon/sunken range is 7/6 tiles, so past 7.5 edge
    // tiles a Dark Templar takes clear shots generic Combat would
    // talk it out of; inside the floor it keeps its hands off.
    assert(BeDarkTemplar.cannonSafeTiles == 7.5)
    assert(BeDarkTemplar.mayEngagePastStatic(7.5))
    assert(BeDarkTemplar.mayEngagePastStatic(12.0))
    assert(BeDarkTemplar.mayEngagePastStatic(Double.PositiveInfinity))
    assert( ! BeDarkTemplar.mayEngagePastStatic(7.49))
    assert( ! BeDarkTemplar.mayEngagePastStatic(3.0))
    assert( ! BeDarkTemplar.mayEngagePastStatic(0.0))
  }

  test("worker swing priority opens at five frames of cooldown") {
    // Owner order: a worker in range outranks every other pick once
    // the swing is nearly ready.
    assert(BeDarkTemplar.workerSwingCooldown == 5)
    assert(BeDarkTemplar.workerSwingReady(cooldownLeft = 0))
    assert(BeDarkTemplar.workerSwingReady(cooldownLeft = 5))
    assert( ! BeDarkTemplar.workerSwingReady(cooldownLeft = 6))
    assert( ! BeDarkTemplar.workerSwingReady(cooldownLeft = 24))
  }
}
