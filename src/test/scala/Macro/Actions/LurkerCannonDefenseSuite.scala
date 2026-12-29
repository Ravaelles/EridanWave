package Macro.Actions

import org.scalatest.funsuite.AnyFunSuite

class LurkerCannonDefenseSuite extends AnyFunSuite {

  test("detected lurkers want one cannon, three or more want two (owner order 2026-12-29)") {
    // Steamhammer PvZ loss: lurkers detected but no minerals left
    // for even one defensive cannon. Demand curve: any lurker
    // presence wants a cannon at the threatened base; a field of
    // three-plus wants the pair.
    assert(LurkerCannonDefense.lurkerCannonsWanted(detectedLurkers = 0) == 0)
    assert(LurkerCannonDefense.lurkerCannonsWanted(detectedLurkers = 1) == 1)
    assert(LurkerCannonDefense.lurkerCannonsWanted(detectedLurkers = 2) == 1)
    assert(LurkerCannonDefense.lurkerCannonsWanted(detectedLurkers = 3) == 2)
    assert(LurkerCannonDefense.lurkerCannonsWanted(detectedLurkers = 8) == 2)
  }

  test("a held natural with a pylon is the defense base; otherwise the threatened base (owner order 2026-12-29)") {
    // Cannons go to the choke of the base we mean to hold: with
    // a powered natural the natural's choke is the line (never
    // build in main around it); with no natural - or one without
    // a pylon to power the guns - the threatened-base pick (the
    // main, when it is the only base) stands.
    assert(LurkerCannonDefense.defenseBaseIsNatural(hasNaturalBase = true, naturalHasPylon = true))
    assert( ! LurkerCannonDefense.defenseBaseIsNatural(hasNaturalBase = true, naturalHasPylon = false))
    assert( ! LurkerCannonDefense.defenseBaseIsNatural(hasNaturalBase = false, naturalHasPylon = false))
    assert( ! LurkerCannonDefense.defenseBaseIsNatural(hasNaturalBase = false, naturalHasPylon = true))
  }

  test("production is cancelled only under 150 minerals while a cannon is still owed (owner order 2026-12-29)") {
    // The release valve is mineral-gated: at/above 150 the bank
    // already affords the cannon, so production keeps running;
    // below it, current Probe/Gateway/Zealot production is
    // cancelled to free the minerals - but only while the
    // threatened base still owes cannons.
    assert(LurkerCannonDefense.mineralReleaseMax == 150)
    def release(minerals: Int = 149, detectedLurkers: Int = 1, cannonsAtBase: Int = 0): Boolean =
      LurkerCannonDefense.lurkerReleaseApplies(minerals, detectedLurkers, cannonsAtBase)
    assert(release())
    assert(release(minerals = 0))
    assert(release(detectedLurkers = 5, cannonsAtBase = 1))
    assert( ! release(minerals = 150))
    assert( ! release(minerals = 300))
    assert( ! release(detectedLurkers = 0))
    assert( ! release(cannonsAtBase = 1))                    // one lurker, one cannon already standing
    assert( ! release(detectedLurkers = 3, cannonsAtBase = 2))
  }
}
