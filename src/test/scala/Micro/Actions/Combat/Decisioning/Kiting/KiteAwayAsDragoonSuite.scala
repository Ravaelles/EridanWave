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
}
