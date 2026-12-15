package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

/**
 * KiteAway-as-dragoon PvZ suite: the findable path for dragoon-vs-ling
 * yields is KiteAway -> KiteAwayAsDragoon -> PvZ -> asDragoon ->
 * dragoonVsZergling, pinned row by row here.
 */
class KiteAwayAsDragoonSuite extends AnyFunSuite {

  import KiteAwayAsDragoon.PvZ

  test("cooling dragoons yield to lings inside 2.7 tiles, nothing else moves them") {
    assert(PvZ.asDragoon(isDragoon = true, zergRules = true, cooldownLeft = 7, lingClose27 = true))
    assert(PvZ.asDragoon(isDragoon = true, zergRules = true, cooldownLeft = 30, lingClose27 = true))
    assert( ! PvZ.asDragoon(isDragoon = true, zergRules = true, cooldownLeft = 6, lingClose27 = true))
    assert( ! PvZ.asDragoon(isDragoon = true, zergRules = true, cooldownLeft = 7, lingClose27 = false))
    assert( ! PvZ.asDragoon(isDragoon = true, zergRules = false, cooldownLeft = 30, lingClose27 = true))
    assert( ! PvZ.asDragoon(isDragoon = false, zergRules = true, cooldownLeft = 30, lingClose27 = true))
  }

  test("the ling rule answers cooldown plus band, nothing else") {
    assert(PvZ.dragoonVsZergling(cooldownLeft = 7, lingClose27 = true))
    assert( ! PvZ.dragoonVsZergling(cooldownLeft = 6, lingClose27 = true))
    assert( ! PvZ.dragoonVsZergling(cooldownLeft = 30, lingClose27 = false))
  }

  test("thin lines kite home between six and fifty ground tiles out") {
    // Owner order (Crona choke): fewer than ten warriors out kiting
    // between six and fifty ground tiles out of the main walks the
    // main instead of searching the fan.
    assert(PvZ.earlyHomeUnits == 10)
    assert(PvZ.earlyHomeNearTiles == 6.0)
    assert(PvZ.earlyHomeFarTiles == 50.0)
    assert(PvZ.retreatsHome(combatUnits = 9, groundDistMainTiles = 6.01))
    assert(PvZ.retreatsHome(combatUnits = 0, groundDistMainTiles = 50.0))
    assert( ! PvZ.retreatsHome(combatUnits = 10, groundDistMainTiles = 20.0))
    assert( ! PvZ.retreatsHome(combatUnits = 9, groundDistMainTiles = 6.0))
    assert( ! PvZ.retreatsHome(combatUnits = 9, groundDistMainTiles = 50.01))
    assert( ! PvZ.retreatsHome(combatUnits = 9, groundDistMainTiles = 0.0))
  }
}
