package Macro.Actions

import Macro.Facts.MacroFacts
import org.scalatest.funsuite.AnyFunSuite

class LurkerCannonDefenseSuite extends AnyFunSuite {

  test("detected lurkers want one cannon, three or more want two (owner order 2026-12-29)") {
    // Steamhammer PvZ loss: lurkers detected but no minerals left
    // for even one defensive cannon. Demand now lives in the
    // single cannon decider (MacroCounting.cannonTargetForBase
    // max term) - this pins the shared kernel both seams read.
    assert(MacroFacts.lurkerCannonsWanted(detectedLurkers = 0) == 0)
    assert(MacroFacts.lurkerCannonsWanted(detectedLurkers = 1) == 1)
    assert(MacroFacts.lurkerCannonsWanted(detectedLurkers = 2) == 1)
    assert(MacroFacts.lurkerCannonsWanted(detectedLurkers = 3) == 2)
    assert(MacroFacts.lurkerCannonsWanted(detectedLurkers = 8) == 2)
    assert(MacroFacts.lurkerPairThreshold == 3)
  }

  test("the natural only owns the line when powered AND actually threatened (owner order 2026-12-29)") {
    // Powered natural + lurkers camping MAIN must not draw
    // cannons to the natural choke while main dies (review fix:
    // the old two-flag kernel could not express location).
    assert(LurkerCannonDefense.defenseBaseIsNatural(
      hasNaturalBase = true, naturalHasCompletePylon = true, lurkersThreatenNatural = true))
    assert( ! LurkerCannonDefense.defenseBaseIsNatural(
      hasNaturalBase = true, naturalHasCompletePylon = true, lurkersThreatenNatural = false))
    assert( ! LurkerCannonDefense.defenseBaseIsNatural(
      hasNaturalBase = true, naturalHasCompletePylon = false, lurkersThreatenNatural = true))
    assert( ! LurkerCannonDefense.defenseBaseIsNatural(
      hasNaturalBase = false, naturalHasCompletePylon = false, lurkersThreatenNatural = false))
  }

  test("production is released only below the cannon package price while cannons are owed (owner order 2026-12-29)") {
    // Package pricing (review fix): Forge-complete owes just
    // the cannon(s) at 150 each - the owner-order 150 ceiling;
    // without a Forge the first cannon really costs
    // Forge+Pylon+Cannon = 400, and cancelling below THAT is
    // what "affordable this cycle" takes.
    assert(LurkerCannonDefense.lurkerReleaseNeededMinerals(toOrder = 1, forgeComplete = true) == 150)
    assert(LurkerCannonDefense.lurkerReleaseNeededMinerals(toOrder = 2, forgeComplete = true) == 300)
    assert(LurkerCannonDefense.lurkerReleaseNeededMinerals(toOrder = 1, forgeComplete = false) == 400)
    def release(minerals: Int = 149, detectedLurkers: Int = 1, cannonsAtBase: Int = 0, forgeComplete: Boolean = true): Boolean =
      LurkerCannonDefense.lurkerReleaseApplies(minerals, detectedLurkers, cannonsAtBase, forgeComplete)
    assert(release())
    assert(release(minerals = 0))
    assert(release(detectedLurkers = 5, cannonsAtBase = 1))
    assert(release(minerals = 399, forgeComplete = false))
    assert( ! release(minerals = 150))
    assert( ! release(minerals = 400, forgeComplete = false))
    assert( ! release(detectedLurkers = 0))
    assert( ! release(cannonsAtBase = 1))
    assert( ! release(detectedLurkers = 3, cannonsAtBase = 2))
  }
}
