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
    // Near a Sunken the whole band rises fifty points: attempts to
    // chew covered colonies from the opening died to ling swarms
    // for want of a real edge - near guns the push needs +110%.
    assert(ForceGlobalAttack.sunkenNearTiles == 15.0)
    assert(ForceGlobalAttack.sunkenNearBonus == 50.0)
    assert( ! ForceGlobalAttack.zergStaticEnter(209.9, sunkenNear = true))
    assert(ForceGlobalAttack.zergStaticEnter(210.0, sunkenNear = true))
    assert(ForceGlobalAttack.zergStaticExit(160.0, sunkenNear = true))
    assert( ! ForceGlobalAttack.zergStaticExit(160.1, sunkenNear = true))
    assert(ForceGlobalAttack.mayHitZergStatic(vsZerg = false, advantaged = false, inOurRange = false))
    assert( ! ForceGlobalAttack.mayHitZergStatic(vsZerg = true, advantaged = false, inOurRange = false))
    assert(ForceGlobalAttack.mayHitZergStatic(vsZerg = true, advantaged = true, inOurRange = false))
    assert(ForceGlobalAttack.mayHitZergStatic(vsZerg = true, advantaged = false, inOurRange = true))
  }

  test("globally weak lines chew masonry only with a crushing local edge") {
    // Owner order: at or below +30% global the line sieges guns only
    // with +100% local - otherwise the latched (or sharp) bar owns
    // the pick. Same combiner for Sunken and Cannon picks.
    assert(ForceGlobalAttack.weakGlobalScore == 130.0)
    assert(ForceGlobalAttack.crushLocalScore == 200.0)
    assert(ForceGlobalAttack.globallyWeak(130.0))
    assert( ! ForceGlobalAttack.globallyWeak(130.1))
    assert(ForceGlobalAttack.crushesLocal(200.0))
    assert( ! ForceGlobalAttack.crushesLocal(199.9))
    assert(ForceGlobalAttack.staticAdvantaged(globalWeak = true, normalAdvantaged = false, localScore = 200.0))
    assert( ! ForceGlobalAttack.staticAdvantaged(globalWeak = true, normalAdvantaged = true, localScore = 150.0))
    assert( ! ForceGlobalAttack.staticAdvantaged(globalWeak = true, normalAdvantaged = true, localScore = 199.9))
    assert(ForceGlobalAttack.staticAdvantaged(globalWeak = false, normalAdvantaged = true, localScore = 100.0))
    assert( ! ForceGlobalAttack.staticAdvantaged(globalWeak = false, normalAdvantaged = false, localScore = 300.0))
  }
}
