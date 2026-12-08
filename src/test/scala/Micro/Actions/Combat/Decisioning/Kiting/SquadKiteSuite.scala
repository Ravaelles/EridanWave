package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

/**
 * Squad kite clock (owner order, 10Zeal_v_Lings): one holder for the
 * whole pack's step-off - the first blade that earns the individual
 * early-kite bar fires every blade at once, and the unanimous release
 * re-arms every gun at once, so the line volleys together and yields
 * together instead of donating one by one. UMS zealot packs facing
 * lings only; ladder and mirrors keep today's individual kite.
 */
class SquadKiteSuite extends AnyFunSuite {

  test("the clock fires only in scope: UMS zealot packs facing lings, never mirrors") {
    // Owner order: simultaneity is a UMS blade doctrine against the
    // swarm - ladder and mirrors keep today's individual kite, so a
    // protoss duelist in the mix vetoes the clock outright and the
    // pack never yields its mirror line to chase ghosts with it.
    assert(SquadKite.inScope(umsMode = true, allZealots = true, foeLings = true, noProtossFoes = true))
    assert( ! SquadKite.inScope(umsMode = false, allZealots = true, foeLings = true, noProtossFoes = true))
    assert( ! SquadKite.inScope(umsMode = true, allZealots = false, foeLings = true, noProtossFoes = true))
    assert( ! SquadKite.inScope(umsMode = true, allZealots = true, foeLings = false, noProtossFoes = true))
    assert( ! SquadKite.inScope(umsMode = true, allZealots = true, foeLings = true, noProtossFoes = false))
  }

  test("quorum of one: the first earned vote fires the whole pack") {
    // Owner order: simultaneity is the doctrine, so one vote suffices -
    // the unanimous release below keeps eagerness honest, never the
    // trigger. No votes means no clock, ever.
    assert(SquadKite.quorumMet(1))
    assert(SquadKite.quorumMet(9))
    assert( ! SquadKite.quorumMet(0))
  }

  test("the release is unanimous: all loaded, clean ground, or the hold window") {
    // Owner order: the pack re-engages the moment every blade stands
    // loaded - all guns speak as one, so the next grind starts with a
    // volley instead of a trickle. Clean ground and the hold window
    // release the same way: kiting air or kiting forever donates the
    // map either way.
    assert(SquadKite.shouldRelease(allLoaded = true, groundClean = false, heldFrames = 0))
    assert(SquadKite.shouldRelease(allLoaded = false, groundClean = true, heldFrames = 0))
    assert(SquadKite.shouldRelease(allLoaded = false, groundClean = false, heldFrames = SquadKite.holdFrames + 1))
    assert( ! SquadKite.shouldRelease(allLoaded = false, groundClean = false, heldFrames = 0))
    assert( ! SquadKite.shouldRelease(allLoaded = false, groundClean = false, heldFrames = SquadKite.holdFrames))
  }
}
