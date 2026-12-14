package Tactic

import org.scalatest.funsuite.AnyFunSuite

class ForceGlobalAttackSuite extends AnyFunSuite {

  private def force(
    protoss: Boolean = true,
    terran: Boolean = false,
    templar: Boolean = true,
    detection: Boolean = false,
    macroGame: Boolean = true): Boolean =
    ForceGlobalAttack.shouldForce(protoss, terran, templar, detection, macroGame)

  test("the unseen blade forces the attack in Protoss and Terran macro games") {
    assert(force())
    assert(force(protoss = false, terran = true))
  }

  test("no blade, no force") {
    assert( ! force(templar = false))
  }

  test("detection ends the window") {
    assert( ! force(detection = true))
  }

  test("other matchups and baseless maps keep their own rules") {
    assert( ! force(protoss = false, terran = false))
    assert( ! force(macroGame = false))
  }

  test("covered statics wait for advantage, free shots stay legal") {
    assert(ForceGlobalAttack.mayHitStatic(forceActive = false, targetIsStaticDefense = true, advantaged = false, inOurRange = false))
    assert(ForceGlobalAttack.mayHitStatic(forceActive = true, targetIsStaticDefense = false, advantaged = false, inOurRange = false))
    assert( ! ForceGlobalAttack.mayHitStatic(forceActive = true, targetIsStaticDefense = true, advantaged = false, inOurRange = false))
    assert(ForceGlobalAttack.mayHitStatic(forceActive = true, targetIsStaticDefense = true, advantaged = true, inOurRange = false))
    assert(ForceGlobalAttack.mayHitStatic(forceActive = true, targetIsStaticDefense = true, advantaged = false, inOurRange = true))
  }

  test("Zerg masonry waits for a real line advantage, free shots stay legal") {
    // Owner order: covered Sunkens/Spores are not walked at piecemeal -
    // the line chews what it can already hit instead. Latched 160/110:
    // the push commits only at +60% and rides the chew down to +10%,
    // so mid-chew losses never flap the line in and out of the Sunken
    // range halfway through the job.
    assert(ForceGlobalAttack.zergStaticEnterScore == 160.0)
    assert(ForceGlobalAttack.zergStaticExitScore == 110.0)
    assert(ForceGlobalAttack.zergStaticEnter(160.0))
    assert( ! ForceGlobalAttack.zergStaticEnter(159.9))
    assert(ForceGlobalAttack.zergStaticExit(110.0))
    assert( ! ForceGlobalAttack.zergStaticExit(110.1))
    assert(ForceGlobalAttack.mayHitZergStatic(vsZerg = false, advantaged = false, inOurRange = false))
    assert( ! ForceGlobalAttack.mayHitZergStatic(vsZerg = true, advantaged = false, inOurRange = false))
    assert(ForceGlobalAttack.mayHitZergStatic(vsZerg = true, advantaged = true, inOurRange = false))
    assert(ForceGlobalAttack.mayHitZergStatic(vsZerg = true, advantaged = false, inOurRange = true))
  }
}
